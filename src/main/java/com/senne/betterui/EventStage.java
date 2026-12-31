package com.senne.betterui;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopArt.Look;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.OptionalDouble;
import java.util.function.IntFunction;
import java.util.function.IntUnaryOperator;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/** The left panel of Events: what the running event asks and its controls, or the time until the next one. */
final class EventStage {
    static final String SUBMIT = "Hand in what I have";
    static final String SEND = "Send";
    /** The same in every state, because the keyboard finds its choice back by this label. */
    static final String BAR = "Bar on screen";
    private static final String TO_UNSCRAMBLE = "Unscramble ";
    private static final String BAR_TIP = "The BossBar button also hides event titles";
    private static final String REACHED = "Goal reached!";
    private static final int FLASH_Z = 200;
    private static final int FLASH_ALPHA = 120;
    private static final String REACHED_REWARD = REACHED + " Your reward comes when the event ends.";
    private static final String FIRST_POINTS = "Your first points already earn you this";
    private static final String FIRST_POINTS_SHORT = "Your first points earn you this";
    private static final String NO_POINTS = "No points yet";
    private static final String LEADING = "You are in the lead";
    private static final String PLACE = "place";

    private static final int GLYPH = 8;
    private static final int LINE = 11;
    private static final int ITEM = 16;
    private static final int URGENT_SECONDS = 30;
    private static final int BIG_WIDTH = 320;

    private static final int BIG_ICON = 56;
    private static final int SMALL_ICON = 32;
    private static final int GLOW = 42;
    private static final int RING = 29;
    private static final int RING_WIDTH = 4;
    private static final int RING_TEXT = 46;
    private static final int SMALL_RING = 8;
    private static final int LIVE_DOT = 5;
    private static final int LIVE_TEXT = 10;

    private static final int SLOT_GAP = 6;
    private static final int SLOT_PAD = 4;
    private static final int MIN_SLOT = 48;
    private static final int MAX_SLOT_HEIGHT = 104;
    private static final int NAME_LINE = 10;
    private static final int NAME_GAP = 3;
    private static final int STATE_LINE = 10;
    private static final int LIST_ROW = 18;
    private static final int LIST_NAME = 22;
    private static final int LIST_CHECK = 14;

    private static final int LETTER_GAP = 4;
    private static final int MAX_LETTER = 44;
    private static final int LETTER = 30;
    private static final int SMALL_LETTER = 22;
    private static final int MIN_LETTER = 12;
    private static final int PANEL_PAD = 8;
    private static final int ANY_GROWTH = 1_000;

    private static final int PLACES = 20;
    private static final int THINGS_WIDTH = 80;
    private static final int MIN_WIDTH_WITH_THINGS = 290;
    private static final int POINTS_HEIGHT = 69;

    private static final int PODIUM = 3;
    /** The same as on the medals of the board. */
    private static final int SILVER = 0xFFB9C4D6;
    private static final int BRONZE = 0xFFC98553;
    private static final int PLACE_GAP = 8;
    private static final int PLACE_LINE = GLYPH + 2;
    private static final int UNIT_GAP = 6;
    private static final int LARGE_SCORE = 6;
    private static final int LEAST_RANKED_SCORE = 3;
    private static final int COMFORTABLE_SCORE = 4;
    private static final List<Float> SCORE_SCALES = List.of(9F, 8F, 7F, 6F, 5F, 4F, 3F, 2F, 1.5F, 1F);
    private static final List<Float> PROMPT_SCALES = List.of(2F, 1.5F, 1F);
    private static final List<Integer> REWARD_SIZES = List.of(32, 24, ITEM);

    private static final String CURTAIN = "block/red_wool";
    private static final String HEM = "block/gold_block";
    private static final String PLANKS = "block/spruce_planks";
    private static final int FOLD = 14;
    private static final int FOLD_LIGHT = MenuPainter.alpha(UiPalette.BACKDROP, 0x20);
    private static final int FOLD_DARK = MenuPainter.alpha(UiPalette.BACKDROP, 0x98);
    private static final int SHADOW = MenuPainter.alpha(UiPalette.BACKDROP, 0x90);
    private static final int SHADOW_HEIGHT = 10;
    private static final int HEM_HEIGHT = 2;
    /** Dark enough for every color of text in front of the curtain. */
    static final int VEIL = MenuPainter.alpha(UiPalette.BACKDROP, 0xB0);
    private static final int VEIL_CORE = 2;
    private static final int BIG_VEIL = 12;
    private static final int SMALL_VEIL = 8;
    private static final int[][] CORNERS = {{0, 0}, {0, 1}, {1, 1}, {1, 0}};
    private static final int FLOOR_SHARE = 5;
    private static final int LOW_FLOOR = 12;
    private static final int LOWEST_FLOOR = 5;
    private static final int TIGHT = 3;
    private static final float[] THING_SCALES = {4.5F, 4, 3.5F, 3, 2.5F, 2, 1.5F};
    private static final int THING_SPACE = 12;

    private static final int CONTROL = 34;
    private static final int SMALL_CONTROL = 20;
    private static final int STATUS = 13;
    private static final int FOOT = 20;
    private static final int TOGGLE_WIDTH = 138;
    private static final int TOGGLE_HEIGHT = 18;
    private static final int HEAD = 18;
    private static final int MIN_OWN = 112;
    private static final int IDLE_TOGGLE = 120;
    /** How deep an item stands on the floor. */
    private static final int STANDS = 8;
    private static final int CLOCK_GAP = 12;
    private static final int CLOCK_SCALE = 3;
    /** Whole pixels of the item with one around it. */
    private static final int CLOCK = CLOCK_SCALE * ITEM + 2;
    /** A wait of hours at the largest scale, in the widest font. */
    private static final int COUNTDOWN_ROOM = 126;
    private static final float[] COUNTDOWN_SCALES = {3, 2, 1.5F, 1};

    private final JsonObject events;
    private final AnswerBox answer;
    private final Font font;
    private final List<Step> steps;
    private final String letters;
    /** A hunt with everything in; servers keep sending how to hand in, but there is nothing left to do. */
    private final boolean finished;
    private final String task;
    private final String how;
    private final List<String> howTip;
    private final List<String> own;
    private final int viewportHeight;
    private final Idle idle;
    private final Plan plan;

    /** One way to arrange the panel; without its text, how it works is still the tooltip of a button. */
    private record Form(boolean big, boolean roomy, boolean how) {
        int pad() {
            return big ? 12 : 8;
        }

        int gap() {
            return big ? 10 : 5;
        }

        /** Between and around the words of a scene. */
        int space() {
            return roomy ? PANEL_PAD : TIGHT;
        }
    }

    private static final List<Form> FORMS = List.of(new Form(true, true, true), new Form(true, true, false),
            new Form(false, true, true), new Form(false, true, false), new Form(false, false, true), new Form(false, false, false));

    private interface Painter {
        void draw(BetterUiScreen s, Rect area);
    }

    /** Over the whole width; the growth is how much higher it may become. What stands on the stage knows how high the floor is for its height. */
    private record Part(int height, int growth, @Nullable IntUnaryOperator floor, Painter painter) {
        static final Part NONE = new Part(0, 0, (s, area) -> { });

        private Part(int height, int growth, Painter painter) {
            this(height, growth, null, painter);
        }

        static Part of(int height, Painter painter) {
            return new Part(height, 0, painter);
        }
    }

    /** From top to bottom; the controls are the first parts, which should be visible without scrolling. */
    private record Plan(Form form, List<Part> parts, int controls) {
        int height() {
            return bottom(parts.size());
        }

        int bottom(int count) {
            return 2 * form.pad() + parts.stream().limit(count).mapToInt(Part::height).sum() + form.gap() * (count - 1);
        }
    }

    private record Step(String name, ItemStack picture, boolean done) {
    }

    /** The own place and points on one row, with a line below it. Without a place the points start at 0. */
    private record Standing(float scale, int placeScale, int placeWidth, int placeHeight, int pointsX, int unitScale, int width,
            Lines next, int space) {
        int row() {
            return Math.max(Math.round(GLYPH * scale), placeHeight);
        }

        int height() {
            return row() + (next.height() == 0 ? 0 : space + next.height());
        }
    }

    /** What the first points bring, from top to bottom. */
    private record Prompt(Lines lead, EventBoard.Flow reward, Lines next, int space) {
        int rewardY() {
            return lead.height() + space;
        }

        int nextY() {
            return reward.height() == 0 ? rewardY() : rewardY() + reward.height() + space;
        }

        int height() {
            return next.height() == 0 ? nextY() - space : nextY() + next.height();
        }
    }

    /** Between events: a clock, the countdown and the button in one row, or the button below them in a narrow window. */
    private record Idle(boolean beside, int height) {
        static Idle of(int width) {
            int room = width - 2 * form(true).pad() - IDLE_TOGGLE - PANEL_PAD - COUNTDOWN_ROOM - CLOCK_GAP;
            boolean beside = room >= CLOCK;
            return new Idle(beside, CLOCK + below(beside));
        }

        private static Form form(boolean beside) {
            return new Form(beside, true, true);
        }

        private static int below(boolean beside) {
            return beside ? 0 : form(beside).gap() + TOGGLE_HEIGHT;
        }

        Form form() {
            return form(beside);
        }

        Rect button(Rect area) {
            int width = Math.min(IDLE_TOGGLE, area.width());
            int y = beside ? area.y() + (area.height() - TOGGLE_HEIGHT) / 2 : area.bottom() - TOGGLE_HEIGHT;
            return new Rect(area.right() - width, y, width, TOGGLE_HEIGHT);
        }

        Rect clock(Rect area) {
            return new Rect(area.x(), area.y() + (area.height() - below(beside) - CLOCK) / 2, CLOCK, CLOCK);
        }

        int floor(int height) {
            return height - clock(new Rect(0, 0, 0, height)).bottom() + STANDS;
        }

        /** Beside the clock and as high as it. */
        Rect words(Rect area) {
            Rect clock = clock(area);
            int x = clock.right() + CLOCK_GAP;
            return new Rect(x, clock.y(), (beside ? button(area).x() - PANEL_PAD : area.right()) - x, clock.height());
        }
    }

    private record Grid(int columns, int rows, int cell, int cellHeight, int lines, List<List<String>> names) {
        int height() {
            return rows * (cellHeight + SLOT_GAP) - SLOT_GAP;
        }
    }

    private record Lines(float scale, List<String> lines) {
        int height() {
            return lines.isEmpty() ? 0 : Math.round((lines.size() * LINE - (LINE - GLYPH)) * scale);
        }
    }

    EventStage(BetterUiScreen s, JsonObject events, int width, int viewportHeight, AnswerBox answer) {
        this.events = events;
        this.answer = answer;
        font = s.font();
        boolean mobs = HubData.string(events, "goalUnit").equals("mobs");
        steps = HubData.objects(events, "steps").stream().map(step -> step(step, mobs)).toList();
        letters = scrambled(events);
        finished = EventsView.live(events) && HubData.string(events, "id").equals("scavenger_hunt") && EventsView.reached(events);
        task = finished ? "" : words(events, "screenTask", "task");
        how = finished || EventsView.quiz(events) && EventsView.reached(events) ? "" : words(events, "screenHow", "how");
        howTip = sentences(how);
        own = own(events, answer.open());
        this.viewportHeight = viewportHeight;
        idle = Idle.of(width);
        plan = EventsView.live(events) ? running(s, width, viewportHeight) : idle();
    }

    /** The least height that shows everything. */
    int height() {
        return plan.height();
    }

    /** Fills the whole area, but a board that is higher than the window must not push the controls out of view. */
    void draw(BetterUiScreen s, Rect area) {
        ShopArt.panel(s.graphics(), area, UiPalette.RAISED, 0);
        List<Part> parts = plan.parts();
        int extra = Math.max(0, Math.min(area.height(), viewportHeight) - plan.height());
        int gaps = parts.size() - 1;
        int rest = Math.max(0, extra - parts.stream().mapToInt(Part::growth).sum());
        int pad = plan.form().pad();
        int y = area.y() + pad + (gaps == 0 ? rest / 2 : 0);
        int space = plan.form().gap() + (gaps == 0 ? 0 : rest / gaps);
        List<Rect> places = new ArrayList<>();
        for (Part part : parts) {
            int height = part.height() + Math.min(extra, part.growth());
            places.add(new Rect(area.x() + pad, y, area.width() - 2 * pad, height));
            y += height + space;
        }
        // The last part that stands on the stage has the floor.
        for (int i = parts.size() - 1; i >= 0; i--) {
            IntUnaryOperator floor = parts.get(i).floor();
            if (floor != null) {
                Rect front = places.get(i);
                int bottom = EventsView.live(events) ? front.bottom() + plan.form().gap() / 2 : area.bottom();
                theatre(s.graphics(), new Rect(area.x(), area.y(), area.width(), bottom - area.y()),
                        front.bottom() - floor.applyAsInt(front.height()), pad - HEM_HEIGHT);
                break;
            }
        }
        for (int i = 0; i < parts.size(); i++) {
            parts.get(i).painter().draw(s, places.get(i));
        }
    }

    /** A wool curtain in folds with a hem along the top, behind a floor of planks. */
    private static void theatre(GuiGraphics g, Rect area, int floor, int hem) {
        Rect wool = new Rect(area.x(), area.y(), area.width(), floor - area.y());
        GameArt.tiles(g, wool, CURTAIN, 1);
        folds(g, wool);
        Rect edge = new Rect(area.x(), area.y() + hem - HEM_HEIGHT, area.width(), HEM_HEIGHT);
        GameArt.tiles(g, edge, HEM, 1);
        GameArt.sky(g, new Rect(area.x(), edge.bottom(), area.width(), SHADOW_HEIGHT), SHADOW, 0);
        Rect planks = new Rect(area.x(), floor, area.width(), area.bottom() - floor);
        GameArt.tiles(g, planks, PLANKS, 1);
        GameArt.sky(g, new Rect(planks.x(), planks.y(), planks.width(), Math.min(SHADOW_HEIGHT, planks.height())), SHADOW, 0);
    }

    /** Every fold is light in its middle and gets darker towards both sides. */
    private static void folds(GuiGraphics g, Rect wool) {
        VertexConsumer out = g.bufferSource().getBuffer(RenderType.gui());
        Matrix4f pose = g.pose().last().pose();
        int count = Math.max(1, Math.round((float) wool.width() / FOLD));
        for (int half = 0; half < 2 * count; half++) {
            int left = wool.x() + half * wool.width() / (2 * count);
            int right = wool.x() + (half + 1) * wool.width() / (2 * count);
            int from = half % 2 == 0 ? FOLD_DARK : FOLD_LIGHT;
            int to = half % 2 == 0 ? FOLD_LIGHT : FOLD_DARK;
            out.addVertex(pose, left, wool.y(), 0).setColor(from);
            out.addVertex(pose, left, wool.bottom(), 0).setColor(from);
            out.addVertex(pose, right, wool.bottom(), 0).setColor(to);
            out.addVertex(pose, right, wool.y(), 0).setColor(to);
        }
        g.flush();
    }

    /** Darkness behind words that is gone at this distance around them, so it has no edge. */
    private static void veil(GuiGraphics g, Rect words, int distance) {
        VertexConsumer out = g.bufferSource().getBuffer(RenderType.gui());
        Matrix4f pose = g.pose().last().pose();
        int[] xs = {words.x() - distance, words.x() - VEIL_CORE, words.right() + VEIL_CORE, words.right() + distance};
        int[] ys = {words.y() - distance, words.y() - VEIL_CORE, words.bottom() + VEIL_CORE, words.bottom() + distance};
        for (int cell = 0; cell < 9; cell++) {
            int column = cell % 3;
            int row = cell / 3;
            // A quad is split from its first to its third corner, which has to run outwards in all four corners.
            int first = column + row == 2 && column != row ? 1 : 0;
            for (int i = 0; i < CORNERS.length; i++) {
                int x = column + CORNERS[(i + first) % CORNERS.length][0];
                int y = row + CORNERS[(i + first) % CORNERS.length][1];
                boolean core = x % 3 != 0 && y % 3 != 0;
                out.addVertex(pose, xs[x], ys[y], 0).setColor(core ? VEIL : MenuPainter.alpha(VEIL, 0));
            }
        }
        g.flush();
    }

    private static Step step(JsonObject step, boolean mob) {
        String name = HubData.string(step, "name");
        ItemStack picture = HubExtras.step(step).map(Pictures::subject).orElseGet(() -> mob ? Pictures.mob(name) : Pictures.item(name));
        return new Step(name, picture, HubData.string(step, "done").equals("true"));
    }

    /** Newer servers also explain a hunt for this screen, where a button hands the items in instead of a command. */
    private static String words(JsonObject events, String forScreen, String general) {
        boolean button = HubData.string(events, "id").equals("scavenger_hunt") && EventsView.canSubmit(events);
        String sent = button ? HubData.string(events, forScreen) : "";
        return sent.isEmpty() ? HubData.string(events, general) : sent;
    }

    private static String scrambled(JsonObject events) {
        String task = HubData.string(events, "task");
        return HubData.string(events, "id").equals("word_scramble") && task.startsWith(TO_UNSCRAMBLE)
                ? task.substring(TO_UNSCRAMBLE.length()).replace(" ", "") : "";
    }

    /** Whether the middle shows how this player does in a ranking; without a score it only repeats the task. */
    private static boolean standing(JsonObject events) {
        return EventsView.ranking(events) && HubData.number(events, "score").isPresent();
    }

    /** The points and the place of this player; empty in a ranking, when neither was sent or when a quiz waits for the answer. */
    private static List<String> own(JsonObject events, boolean answering) {
        OptionalDouble score = HubData.number(events, "score");
        int rank = (int) HubData.number(events, "rank").orElse(0);
        if (!EventsView.live(events) || standing(events) || answering || EventsView.quiz(events) && !EventsView.reached(events)
                || score.isEmpty() && rank <= 0) {
            return List.of();
        }
        String points = score.isEmpty() ? "" : HubData.amount(score.getAsDouble()) + (score.getAsDouble() == 1 ? " point" : " points");
        return List.of(points, rank > 0 ? ordinal(rank) + " place" : "No place yet");
    }

    static String ordinal(int rank) {
        int last = rank % 10;
        boolean teen = rank % 100 / 10 == 1;
        return String.format(Locale.ROOT, "%,d", rank) + (teen || last == 0 || last > 3 ? "th" : last == 1 ? "st" : last == 2 ? "nd" : "rd");
    }

    /** The fullest form that fits the window, else the fullest one that shows its controls without scrolling. */
    private Plan running(BetterUiScreen s, int width, int room) {
        boolean tooltip = answer.open() || EventsView.canSubmit(events);
        List<Form> forms = FORMS.stream().filter(form -> !form.big() || width >= BIG_WIDTH)
                .filter(form -> form.how() || tooltip && !how.isEmpty()).toList();
        return forms.stream().map(form -> plan(s, width, room, form)).filter(plan -> plan.height() <= room).findFirst().orElseGet(() -> {
            List<Plan> full = forms.stream().filter(Form::how).map(form -> plan(s, width, room, form)).toList();
            return full.stream().filter(plan -> plan.bottom(plan.controls()) <= room).findFirst().orElse(full.getLast());
        });
    }

    private Plan plan(BetterUiScreen s, int width, int room, Form form) {
        int inner = width - 2 * form.pad();
        List<Part> parts = new ArrayList<>();
        add(parts, form.big() ? bigHeader(inner) : smallHeader(inner));
        add(parts, middle(inner, form));
        add(parts, form.big() ? bigControls(inner) : smallControls(inner));
        if (!form.big()) {
            add(parts, foot(inner));
        }
        int controls = parts.size();
        add(parts, uncut(text(reward(), inner, UiPalette.TEXT), form, parts, room));
        if (!form.big() && form.how()) {
            add(parts, uncut(text(how, inner, UiPalette.TEXT), form, parts, room));
        }
        if (!EventsView.ranking(events)) {
            add(parts, gift(s, inner, form.gap()));
        }
        if (form.big()) {
            add(parts, bottom(inner, form.how() && !howIsControl() ? how : ""));
            controls = parts.size();
        }
        return new Plan(form, List.copyOf(parts), controls);
    }

    private static void add(List<Part> parts, Part part) {
        if (part.height() > 0) {
            parts.add(part);
        }
    }

    /** A paragraph that the bottom of the window would cut starts right below it, so the page opens on whole lines. */
    private static Part uncut(Part text, Form form, List<Part> above, int room) {
        int top = new Plan(form, above, above.size()).height() - form.pad() + form.gap();
        if (top >= room || top + text.height() <= room) {
            return text;
        }
        return Part.of(room - top + text.height(), (s, area) ->
                text.painter().draw(s, new Rect(area.x(), area.bottom() - text.height(), area.width(), text.height())));
    }

    /** The board shows every reward it gets, so this is only for a server that sends no rows. */
    private String reward() {
        return HubData.objects(events, "rewards").isEmpty() && !EventsView.ranking(events) ? EventsView.rewardLine(events) : "";
    }

    private Part text(String value, int inner, int color) {
        List<String> lines = wrap(value, inner);
        return Part.of(new Lines(1, lines).height(), (s, area) -> lines(s.graphics(), lines, area.x(), area.y(), color));
    }

    private Part gift(BetterUiScreen s, int inner, int gap) {
        EventBoard.Gift gift = EventBoard.community(s, events, inner);
        int above = 1 + gap;
        return gift.height() == 0 ? Part.NONE : Part.of(above + gift.height(), (screen, area) -> {
            screen.fill(area.x(), area.y(), area.width(), 1, UiPalette.BORDER);
            gift.draw(screen, new Rect(area.x(), area.y() + above, area.width(), gift.height()));
        });
    }

    private Part bigHeader(int inner) {
        int left = BIG_ICON + 14;
        int clock = clockWidth(true);
        int room = inner - left - clock - PANEL_PAD;
        Lines title = fitted(HubData.string(events, "title"), room, 2, 1.5F, 1);
        List<String> task = wrap(letters.isEmpty() ? headerTask() : "Put the letters in the right order", room);
        ItemStack picture = picture();
        int titleY = 18;
        int taskY = titleY + title.height() + 5;
        int height = Math.max(2 * RING, taskY + task.size() * LINE);
        return new Part(height, 0, high -> high - BIG_ICON + STANDS, (s, area) -> {
            GuiGraphics g = s.graphics();
            int x = area.x() + left;
            int first = LIVE_TEXT + font.width("LIVE") + (urgent() ? PANEL_PAD + font.width("Ending soon") : 0);
            int words = Math.min(room, Math.max(first, Math.max(width(title), width(new Lines(1, task)))));
            veil(g, new Rect(x, area.y() + 4, words, taskY + task.size() * LINE - 4), BIG_VEIL);
            veil(g, new Rect(area.right() - clock, area.y(), clock, 2 * RING), BIG_VEIL);
            ShopArt.glow(g, area.x() + 6 + BIG_ICON / 2, area.y() + 2 + BIG_ICON / 2, GLOW, UiPalette.TEXT);
            ShopArt.item(g, font, picture, area.x() + 6, area.y(), (float) BIG_ICON / ITEM, 0, 0);
            int live = live(g, x, area.y() + 4);
            if (urgent() && live + PANEL_PAD + font.width("Ending soon") <= x + room) {
                ShopArt.text(g, font, "Ending soon", live + PANEL_PAD, area.y() + 4, 1, UiPalette.ORANGE);
            }
            lines(g, title, x, area.y() + titleY, UiPalette.TEXT);
            lines(g, task, x, area.y() + taskY, UiPalette.TEXT);
            bigClock(g, area.right() - clock, area.y(), clock);
        });
    }

    private Part smallHeader(int inner) {
        int left = SMALL_ICON + 6;
        int clock = clockWidth(false);
        int room = inner - left - clock - 6;
        Lines title = fitted(HubData.string(events, "title"), room, 1.5F, 1);
        List<String> beside = wrap(headerTask(), room);
        boolean fits = beside.size() <= 1;
        List<String> task = fits ? beside : wrap(headerTask(), inner);
        ItemStack picture = picture();
        int taskY = 3 + title.height() + 5;
        int header = Math.max(SMALL_ICON, fits ? taskY + task.size() * GLYPH : taskY - 5);
        int height = fits ? header : header + SLOT_PAD + new Lines(1, task).height();
        return new Part(height, 0, high -> high - SMALL_ICON + STANDS, (s, area) -> {
            GuiGraphics g = s.graphics();
            int x = area.x() + left;
            int told = width(new Lines(1, task));
            veil(g, new Rect(x, area.y() + 3, fits ? Math.max(width(title), told) : width(title), (fits ? height : taskY - 5) - 3), SMALL_VEIL);
            veil(g, new Rect(area.right() - clock, area.y(), clock, GLYPH + SLOT_PAD + 2 * SMALL_RING), SMALL_VEIL);
            if (!fits) {
                veil(g, new Rect(area.x(), area.y() + header + SLOT_PAD, told, height - header - SLOT_PAD), SMALL_VEIL);
            }
            ShopArt.item(g, font, picture, area.x(), area.y(), (float) SMALL_ICON / ITEM, 0, 0);
            lines(g, title, x, area.y() + 3, UiPalette.TEXT);
            lines(g, task, fits ? x : area.x(), area.y() + (fits ? taskY : header + SLOT_PAD), UiPalette.TEXT);
            live(g, area.right() - LIVE_TEXT - font.width("LIVE"), area.y());
            smallClock(g, area.right(), area.y() + GLYPH + SLOT_PAD);
        });
    }

    private ItemStack picture() {
        return Pictures.event(HubData.string(events, "id"), HubData.string(events, "title"));
    }

    /** Empty when the middle already shows the task. */
    private String headerTask() {
        return letters.isEmpty() && !asksInTheMiddle() ? task : "";
    }

    private boolean asksInTheMiddle() {
        return !finished && !standing(events) && EventsView.guided(events) && (EventsView.quiz(events) || steps.isEmpty() && goal().isEmpty());
    }

    private OptionalDouble goal() {
        return HubData.number(events, "goal");
    }

    /** Returns the right edge. */
    private int live(GuiGraphics g, int x, int y) {
        ShopArt.panel(g, new Rect(x, y + 2, LIVE_DOT, LIVE_DOT), UiPalette.RED, 0);
        ShopArt.text(g, font, "LIVE", x + LIVE_TEXT, y, 1, UiPalette.RED);
        return x + LIVE_TEXT + font.width("LIVE");
    }

    private OptionalDouble remaining() {
        return HubData.number(events, "remaining");
    }

    private boolean urgent() {
        return remaining().orElse(Double.MAX_VALUE) <= URGENT_SECONDS;
    }

    /** Without the length of the event a ring would only be a guess. */
    private boolean ringed() {
        return remaining().isPresent() && duration() > 0;
    }

    private double duration() {
        return HubData.number(events, "duration").orElse(0);
    }

    private static String time(OptionalDouble seconds) {
        if (seconds.isEmpty()) {
            return "unknown";
        }
        String clock = EventsView.clock(seconds.getAsDouble());
        return clock.isEmpty() ? HubData.duration(seconds.getAsDouble()) : clock;
    }

    private int clockWidth(boolean big) {
        String time = time(remaining());
        if (!big) {
            return Math.max(LIVE_TEXT + font.width("LIVE"), font.width(time) + SLOT_PAD + (ringed() ? 2 * SMALL_RING : Icon.CLOCK.width()));
        }
        return ringed() ? 2 * RING + 1 : Math.max(font.width("Time left"), 2 * font.width(time)) + SLOT_PAD;
    }

    private int timeColor() {
        return urgent() ? UiPalette.ORANGE : UiPalette.TEXT;
    }

    private void bigClock(GuiGraphics g, int x, int y, int width) {
        String time = time(remaining());
        if (!ringed()) {
            right(g, "Time left", x + width, y + SLOT_PAD, 1, UiPalette.TEXT);
            right(g, time, x + width, y + 18, Math.max(1, ShopArt.scaleFor(font, time, width, 2, 1)), timeColor());
            return;
        }
        double seconds = remaining().orElse(0);
        int cx = x + RING;
        int cy = y + RING;
        ShopArt.ring(g, cx, cy, RING, RING_WIDTH, seconds / duration(), urgent() ? UiPalette.ORANGE : UiPalette.CYAN);
        centered(g, font.width(time) <= RING_TEXT ? time : HubData.duration(seconds), cx, cy - GLYPH / 2, 1, timeColor());
    }

    private void smallClock(GuiGraphics g, int right, int y) {
        int size = ringed() ? 2 * SMALL_RING : Icon.CLOCK.width();
        if (ringed()) {
            ShopArt.ring(g, right - SMALL_RING, y + SMALL_RING, SMALL_RING, 3, remaining().orElse(0) / duration(),
                    urgent() ? UiPalette.ORANGE : UiPalette.CYAN);
        } else {
            ShopArt.icon(g, Icon.CLOCK, right - size, y + SLOT_PAD, 1, UiPalette.TEXT);
        }
        right(g, time(remaining()), right - size - SLOT_PAD, y + SLOT_PAD, 1, timeColor());
    }

    private Part middle(int inner, Form form) {
        if (standing(events)) {
            return rank() > 0 || score() > 0 ? place(inner, form) : firstPoints(inner, form);
        }
        if (!letters.isEmpty()) {
            return letterTiles(inner, form.roomy());
        }
        if (asksInTheMiddle()) {
            return question(inner, form.roomy());
        }
        if (!steps.isEmpty()) {
            return checklist(inner, form.roomy());
        }
        if (goal().isPresent()) {
            return form.roomy() ? points(inner) : progressBar(inner);
        }
        return finished ? Part.NONE : objective(inner);
    }

    private Part letterTiles(int inner, boolean roomy) {
        int pad = roomy ? PANEL_PAD : 0;
        int wanted = letterSize(inner - 2 * pad, Integer.MAX_VALUE, roomy ? LETTER : SMALL_LETTER);
        int height = lettersHeight(inner - 2 * pad, wanted) + 2 * pad;
        return new Part(height, roomy ? ANY_GROWTH : 0, (s, area) -> {
            GuiGraphics g = s.graphics();
            if (roomy) {
                ShopArt.panel(g, area, UiPalette.BACKDROP, UiPalette.BORDER);
            }
            int size = letterSize(area.width() - 2 * pad, area.height() - 2 * pad, roomy ? MAX_LETTER : SMALL_LETTER);
            int columns = letterColumns(area.width() - 2 * pad, size);
            int top = area.y() + (area.height() - lettersHeight(area.width() - 2 * pad, size)) / 2;
            for (int i = 0; i < letters.length(); i++) {
                int inRow = Math.min(columns, letters.length() - i / columns * columns);
                int left = area.x() + (area.width() - inRow * (size + LETTER_GAP) + LETTER_GAP) / 2;
                letter(g, letters.substring(i, i + 1),
                        new Rect(left + i % columns * (size + LETTER_GAP), top + i / columns * (size + LETTER_GAP), size, size));
            }
        });
    }

    private void letter(GuiGraphics g, String letter, Rect tile) {
        float scale = tile.width() >= 36 ? 3 : tile.width() >= SMALL_LETTER ? 2 : 1;
        ShopArt.panel(g, tile, UiPalette.HOVER, UiPalette.CYAN);
        centered(g, letter, tile.x() + tile.width() / 2, tile.y() + (tile.height() - Math.round(GLYPH * scale)) / 2 + 1, scale, UiPalette.TEXT);
    }

    /** The largest size up to this one with which all letters fit, in one row if they can. */
    private int letterSize(int width, int height, int largest) {
        int oneRow = Math.min(largest, (width + LETTER_GAP) / letters.length() - LETTER_GAP);
        if (oneRow >= SMALL_LETTER && oneRow <= height) {
            return oneRow;
        }
        int size = largest;
        while (size > MIN_LETTER && lettersHeight(width, size) > height) {
            size--;
        }
        return size;
    }

    private int letterColumns(int width, int size) {
        int fit = Math.clamp((width + LETTER_GAP) / (size + LETTER_GAP), 1, letters.length());
        return Math.ceilDiv(letters.length(), Math.ceilDiv(letters.length(), fit));
    }

    private int lettersHeight(int width, int size) {
        return Math.ceilDiv(letters.length(), letterColumns(width, size)) * (size + LETTER_GAP) - LETTER_GAP;
    }

    private Part question(int inner, boolean roomy) {
        int room = inner - 2 * PANEL_PAD;
        List<Lines> sizes = Stream.of(2F, 1.5F, 1F).map(scale -> new Lines(scale, wrap(task, (int) (room / scale)))).toList();
        Lines least = roomy && sizes.get(1).lines().size() <= 3 ? sizes.get(1) : sizes.getLast();
        return new Part(least.height() + 2 * PANEL_PAD, roomy ? ANY_GROWTH : 0, (s, area) -> {
            GuiGraphics g = s.graphics();
            ShopArt.panel(g, area, UiPalette.BACKDROP, UiPalette.BORDER);
            Lines shown = sizes.stream().filter(lines -> lines.height() <= area.height() - 2 * PANEL_PAD).findFirst().orElse(least);
            centered(g, shown, area.x() + area.width() / 2, area.y() + (area.height() - shown.height()) / 2, UiPalette.TEXT);
        });
    }

    /** What an older server says about the event, with its list on a line of its own. */
    private Part objective(int inner) {
        Lines lines = new Lines(1, wrap(HubData.string(events, "objective"), inner - 2 * PANEL_PAD));
        return lines.lines().isEmpty() ? Part.NONE : new Part(lines.height() + 2 * PANEL_PAD, ANY_GROWTH, (s, area) -> {
            ShopArt.panel(s.graphics(), area, UiPalette.BACKDROP, UiPalette.BORDER);
            lines(s.graphics(), lines, area.x() + PANEL_PAD, area.y() + (area.height() - lines.height()) / 2, UiPalette.TEXT);
        });
    }

    private Part checklist(int inner, boolean roomy) {
        int below = goal().isPresent() ? LINE + 1 : 0;
        Grid tiles = grid(inner, false, 2 * SLOT_PAD + (roomy ? 24 + STATE_LINE : ITEM) + NAME_GAP);
        Grid list = grid(inner, true, 0);
        boolean asList = !roomy && list.height() < tiles.height();
        Grid grid = asList ? list : tiles;
        int growth = asList ? 0 : grid.rows() * Math.max(0, MAX_SLOT_HEIGHT - grid.cellHeight());
        return new Part(below + grid.height(), growth, (s, area) -> {
            if (below > 0) {
                progressLine(s.graphics(), area);
            }
            int height = (area.height() - below + SLOT_GAP) / grid.rows() - SLOT_GAP;
            for (int i = 0; i < steps.size(); i++) {
                Rect cell = new Rect(area.x() + i % grid.columns() * (grid.cell() + SLOT_GAP),
                        area.y() + below + i / grid.columns() * (height + SLOT_GAP), grid.cell(), height);
                if (asList) {
                    row(s.graphics(), steps.get(i), grid.names().get(i), cell);
                } else {
                    tile(s.graphics(), steps.get(i), grid.names().get(i), grid.lines(), cell, roomy);
                }
            }
        });
    }

    private Grid grid(int inner, boolean list, int above) {
        int sides = list ? LIST_NAME + LIST_CHECK : 2 * SLOT_PAD - 2;
        int widest = steps.stream().flatMap(step -> list ? Stream.of(step.name()) : Arrays.stream(step.name().split(" ")))
                .mapToInt(font::width).max().orElse(0);
        int fit = Math.clamp((inner + SLOT_GAP) / (Math.max(MIN_SLOT, widest + sides) + SLOT_GAP), 1, steps.size());
        int rows = Math.ceilDiv(steps.size(), fit);
        int columns = Math.ceilDiv(steps.size(), rows);
        int cell = (inner + SLOT_GAP) / columns - SLOT_GAP;
        List<List<String>> names = steps.stream().map(step -> wrap(step.name(), cell - sides)).toList();
        int lines = names.stream().mapToInt(List::size).max().orElse(0);
        return new Grid(columns, rows, cell, list ? Math.max(LIST_ROW, lines * NAME_LINE + 2) : above + lines * NAME_LINE, lines, names);
    }

    private void tile(GuiGraphics g, Step step, List<String> name, int nameLines, Rect r, boolean roomy) {
        ShopArt.panel(g, r, step.done() ? UiPalette.DONE_FILL : UiPalette.BACKDROP, step.done() ? UiPalette.GREEN : UiPalette.BORDER);
        int text = NAME_GAP + nameLines * NAME_LINE + (roomy ? STATE_LINE : 0);
        int room = Math.min(r.width(), r.height() - text) - 2 * SLOT_PAD;
        // Half steps keep the pixels of an item even; the small tile leaves its corner free for the check.
        float scale = Math.clamp(room * 2 / ITEM, 2, roomy ? 5 : 3) / 2F;
        int size = Math.round(ITEM * scale);
        int middle = r.x() + r.width() / 2;
        int y = r.y() + (r.height() - size - text) / 2 + 1;
        thing(g, step, middle - size / 2, y, size);
        y += size + NAME_GAP;
        for (String line : name) {
            centered(g, line, middle, y, 1, UiPalette.TEXT);
            y += NAME_LINE;
        }
        if (roomy) {
            state(g, step, middle, r.y() + (r.height() + size + text) / 2 + 1 - STATE_LINE);
        } else if (step.done()) {
            ShopArt.icon(g, Icon.CHECK, r.right() - 11, r.y() + 3, 1, UiPalette.GREEN);
        }
        finishing(g, step, r);
    }

    private void thing(GuiGraphics g, Step step, int x, int y, int size) {
        if (step.picture().isEmpty()) {
            int scale = size / ITEM;
            ShopArt.icon(g, Icon.FIND, x + (size - Icon.FIND.width() * scale) / 2, y + (size - Icon.FIND.height() * scale) / 2, scale, UiPalette.DISABLED);
        } else {
            ShopArt.item(g, font, step.picture(), x, y, (float) size / ITEM, 0, 0);
        }
    }

    private void state(GuiGraphics g, Step step, int middle, int y) {
        if (!step.done()) {
            centered(g, "to do", middle, y, 1, UiPalette.MUTED);
            return;
        }
        String done = switch (HubData.string(events, "id")) {
            case "scavenger_hunt" -> "in";
            case "precision_craft" -> "made";
            case "variety_mob_bounty" -> "beaten";
            default -> "done";
        };
        ShopArt.chip(g, font, Icon.CHECK, done, middle - ShopArt.chipWidth(font, Icon.CHECK, done) / 2, y, UiPalette.GREEN);
    }

    private void row(GuiGraphics g, Step step, List<String> name, Rect r) {
        ShopArt.panel(g, r, step.done() ? UiPalette.DONE_FILL : UiPalette.BACKDROP, step.done() ? UiPalette.GREEN : UiPalette.BORDER);
        thing(g, step, r.x() + 3, r.y() + (r.height() - ITEM) / 2, ITEM);
        int y = r.y() + (r.height() - name.size() * NAME_LINE + NAME_LINE - GLYPH) / 2;
        for (String line : name) {
            ShopArt.text(g, font, line, r.x() + LIST_NAME, y, 1, UiPalette.TEXT);
            y += NAME_LINE;
        }
        if (step.done()) {
            ShopArt.icon(g, Icon.CHECK, r.right() - LIST_CHECK + 3, r.y() + (r.height() - Icon.CHECK.height()) / 2, 1, UiPalette.GREEN);
        }
        finishing(g, step, r);
    }

    /** A step that was just finished flashes over its items. */
    private void finishing(GuiGraphics g, Step step, Rect r) {
        float t = Motion.flash(List.of("event-step", HubData.string(events, "id"), step.name()), step.done());
        if (t >= 0) {
            g.fill(r.x(), r.y(), r.right(), r.bottom(), FLASH_Z, MenuPainter.alpha(UiPalette.GREEN, Math.round(FLASH_ALPHA * (1 - t))));
            Motion.sparks(g, r.x() + r.width() / 2, r.y() + r.height() / 2, r.width() / 2, r.height() / 2, t, UiPalette.GREEN, UiPalette.GOLD);
        }
    }

    private double done() {
        return HubData.number(events, "progress").orElse(0);
    }

    private double share() {
        double goal = goal().orElse(0);
        return goal > 0 ? Math.clamp(done() / goal, 0, 1) : 1;
    }

    private String ofGoal() {
        return ("of " + HubData.amount(goal().orElse(0)) + " " + HubData.string(events, "goalUnit")).strip();
    }

    private void progressLine(GuiGraphics g, Rect area) {
        String value = HubData.amount(done()) + " " + ofGoal();
        right(g, value, area.right(), area.y(), 1, UiPalette.TEXT);
        progressName(g, area.x(), area.y(), area.width() - font.width(value) - PANEL_PAD);
    }

    private void progressName(GuiGraphics g, int x, int y, int room) {
        boolean reached = EventsView.reached(events) && !finished;
        List<String> names = reached ? List.of(REACHED_REWARD, REACHED) : List.of("Your progress", "Progress");
        ShopArt.text(g, font, ShopArt.fitting(font, names, room), x, y, 1, reached ? UiPalette.GREEN : UiPalette.TEXT);
    }

    private Part progressBar(int inner) {
        return Part.of(LINE + 1 + GLYPH, (s, area) -> {
            progressLine(s.graphics(), area);
            pieces(s.graphics(), new Rect(area.x(), area.y() + LINE + 1, area.width(), GLYPH));
        });
    }

    /** A place of the bar is only full when all its points are there, but the first points are never hidden. */
    private void pieces(GuiGraphics g, Rect area) {
        int places = (int) Math.clamp(goal().orElse(0), 1, PLACES);
        int filled = (int) (places * share() + 1E-6);
        filled = done() > 0 ? Math.max(1, filled) : filled;
        float shown = Motion.fill(List.of("event-progress", HubData.string(events, "id")), filled / (double) places);
        ShopArt.pieces(g, area, Math.round(shown * places), places, UiPalette.GREEN);
    }

    private Part points(int inner) {
        List<ItemStack> things = inner < MIN_WIDTH_WITH_THINGS ? List.of() : things();
        int left = things.isEmpty() ? PANEL_PAD : THINGS_WIDTH + 2 * PANEL_PAD;
        return new Part(POINTS_HEIGHT, ANY_GROWTH, (s, area) -> {
            GuiGraphics g = s.graphics();
            ShopArt.panel(g, area, UiPalette.BACKDROP, UiPalette.BORDER);
            if (!things.isEmpty()) {
                Rect heap = new Rect(area.x() + PANEL_PAD, area.y() + PANEL_PAD, THINGS_WIDTH, area.height() - 2 * PANEL_PAD);
                ShopArt.heap(g, font, things, heap);
            }
            int x = area.x() + left;
            int room = area.right() - PANEL_PAD - x;
            int y = area.y() + (area.height() - POINTS_HEIGHT) / 2 + PANEL_PAD;
            progressName(g, x, y, room);
            String done = HubData.amount(done());
            float scale = Math.max(1, ShopArt.scaleFor(font, done, room - font.width(ofGoal()) - 6, 3, 2, 1.5F, 1));
            int base = y + 13 + 3 * GLYPH;
            ShopArt.text(g, font, done, x, base - Math.round(GLYPH * scale), scale, UiPalette.TEXT);
            ShopArt.text(g, font, ofGoal(), x + Math.round(font.width(done) * scale) + 6, base - GLYPH - (scale > 1 ? 2 : 0), 1, UiPalette.TEXT);
            pieces(g, new Rect(x, base + 5, room, 10));
        });
    }

    private int rank() {
        return (int) HubData.number(events, "rank").orElse(0);
    }

    private double score() {
        return HubData.number(events, "score").orElse(0);
    }

    /** What the place above takes, as the server counted it; empty when it was not sent. */
    private String ahead() {
        JsonObject ahead = HubData.section(events, "ahead");
        int place = (int) HubData.number(ahead, "place").orElse(0);
        double points = HubData.number(ahead, "points").orElse(0);
        if (place <= 0 || points <= 0) {
            return "";
        }
        boolean more = score() > 0;
        return HubData.amount(points) + (more ? " more" : "") + (points == 1 ? " point" : " points")
                + " for " + ordinal(place) + " place" + (more ? "" : " right now");
    }

    /** The own place and points in the middle, as large as they fit, above what the place above takes. */
    private Part place(int inner, Form form) {
        int rank = rank();
        String ordinal = rank > 0 ? ordinal(rank) : "";
        String points = HubData.amount(score());
        String unit = score() == 1 ? "point" : "points";
        String next = rank == 1 ? LEADING : ahead();
        List<Standing> all = SCORE_SCALES.stream().map(scale -> standing(scale, rank, ordinal, points, unit, next, inner, form.space())).toList();
        List<Standing> fitting = all.stream().filter(size -> size.width() <= inner).toList();
        List<Standing> sizes = fitting.isEmpty() ? List.of(all.getLast()) : fitting;
        Standing least = upTo(sizes, form.roomy() || rank > 0 ? LEAST_RANKED_SCORE : 2);
        IntFunction<Standing> largest = height -> sizes.stream().filter(size -> size.height() <= height).findFirst().orElse(least);
        IntUnaryOperator digitsHeight = height -> Math.round(GLYPH * largest.apply(height).scale());
        return scene(form, least.height(), upTo(sizes, COMFORTABLE_SCORE).height(), digitsHeight, (s, sky) -> {
            GuiGraphics g = s.graphics();
            Standing shown = largest.apply(sky.height());
            int middle = sky.x() + sky.width() / 2;
            int x = middle - shown.width() / 2;
            int y = sky.y() + (sky.height() - shown.height()) / 2;
            veil(g, around(middle, y, Math.max(shown.width(), width(shown.next())), shown.height()), form.pad());
            placed(g, rank, ordinal, shown, x, y + (shown.row() - shown.placeHeight()) / 2);
            x += shown.pointsX();
            int digits = Math.round(GLYPH * shown.scale());
            int top = y + (shown.row() - digits) / 2;
            ShopArt.text(g, font, points, x, top, shown.scale(), UiPalette.TEXT);
            // The lowest row of a glyph is empty, so this puts both on one line.
            int unitY = top + Math.round((GLYPH - 1) * shown.scale()) - (GLYPH - 1) * shown.unitScale();
            ShopArt.text(g, font, unit, x + Math.round(font.width(points) * shown.scale()) + UNIT_GAP, unitY, shown.unitScale(), UiPalette.TEXT);
            centered(g, shown.next(), middle, y + shown.row() + shown.space(), rank == 1 ? UiPalette.GOLD : UiPalette.TEXT);
        });
    }

    private static Standing upTo(List<Standing> largestFirst, float scale) {
        return largestFirst.stream().filter(size -> size.scale() <= scale).findFirst().orElse(largestFirst.getLast());
    }

    private Standing standing(float scale, int rank, String ordinal, String points, String unit, String next, int inner, int space) {
        int placeScale = Math.max(scale < LEAST_RANKED_SCORE ? 1 : 2, (int) (scale / 3));
        int placeWidth = ordinal.isEmpty() ? 0 : Math.max(font.width(ordinal) * placeScale, font.width(PLACE));
        int placeHeight = ordinal.isEmpty() ? 0 : GLYPH * placeScale + PLACE_LINE;
        // A place on the podium stands further away, so it never reads as a digit of the points.
        int gap = rank <= PODIUM ? Math.max(PLACE_GAP, Math.round(2 * scale)) : PLACE_GAP;
        int pointsX = ordinal.isEmpty() ? 0 : placeWidth + gap;
        int unitScale = scale >= LARGE_SCORE ? 2 : 1;
        int width = pointsX + Math.round(font.width(points) * scale) + UNIT_GAP + font.width(unit) * unitScale;
        boolean largeNext = scale >= LARGE_SCORE && ShopArt.scaleFor(font, next, inner, 1.5F) > 0;
        Lines below = largeNext ? new Lines(1.5F, wrap(next, inner)) : new Lines(1, wrap(next, inner));
        return new Standing(scale, placeScale, placeWidth, placeHeight, pointsX, unitScale, width, below, space);
    }

    private void placed(GuiGraphics g, int rank, String ordinal, Standing shown, int x, int y) {
        if (!ordinal.isEmpty()) {
            int middle = x + shown.placeWidth() / 2;
            centered(g, ordinal, middle, y, shown.placeScale(), placeColor(rank));
            centered(g, PLACE, middle, y + shown.placeHeight() - GLYPH, 1, UiPalette.TEXT);
        }
    }

    private static int placeColor(int rank) {
        return switch (rank) {
            case 1 -> UiPalette.GOLD;
            case 2 -> SILVER;
            case 3 -> BRONZE;
            default -> UiPalette.TEXT;
        };
    }

    /** Before the first points: the reward they earn, and below that what a place on the podium takes. */
    private Part firstPoints(int inner, Form form) {
        List<EventBoard.Flow> rewards = REWARD_SIZES.stream().map(size -> EventBoard.takePart(font, events, inner, size)).toList();
        boolean shorter = !form.roomy() && font.width(FIRST_POINTS) > inner && font.width(FIRST_POINTS_SHORT) <= inner;
        String lead = rewards.getLast().height() == 0 ? NO_POINTS : shorter ? FIRST_POINTS_SHORT : FIRST_POINTS;
        List<Lines> leads = PROMPT_SCALES.stream().map(scale -> new Lines(scale, wrap(lead, (int) (inner / scale))))
                .filter(lines -> lines.scale() == 1 || lines.lines().size() == 1).toList();
        Lines next = new Lines(1, wrap(ahead(), inner));
        List<Prompt> sizes = rewards.stream().flatMap(reward -> leads.stream().map(words -> new Prompt(words, reward, next, form.space()))).toList();
        Prompt least = sizes.getLast();
        int wanted = new Prompt(leads.getLast(), rewards.get(1), next, form.space()).height();
        return scene(form, least.height(), wanted, height -> Integer.MAX_VALUE, (s, sky) -> {
            GuiGraphics g = s.graphics();
            Prompt shown = sizes.stream().filter(size -> size.height() <= sky.height()).findFirst().orElse(least);
            int middle = sky.x() + sky.width() / 2;
            int y = sky.y() + (sky.height() - shown.height()) / 2;
            veil(g, around(middle, y, Math.max(shown.reward().width(), Math.max(width(shown.lead()), width(next))), shown.height()), form.pad());
            centered(g, shown.lead(), middle, y, UiPalette.TEXT);
            shown.reward().draw(g, font, middle - shown.reward().width() / 2, y + shown.rewardY());
            centered(g, next, middle, y + shown.nextY(), UiPalette.TEXT);
        });
    }

    /** The words in front of the curtain and the things below them on the floor; for each height of the words the things have a largest size. */
    private Part scene(Form form, int least, int wanted, IntUnaryOperator largestThing, Painter words) {
        List<ItemStack> things = things();
        int around = 2 * form.space();
        int low = form.roomy() ? LOW_FLOOR : LOWEST_FLOOR;
        IntUnaryOperator thing = height -> things.isEmpty() ? 0 : thingSize(height - around, wanted, largestThing);
        IntUnaryOperator empty = height -> Math.clamp(height / FLOOR_SHARE, low, Math.max(low, height - wanted - around));
        IntUnaryOperator floor = height -> {
            int size = thing.applyAsInt(height);
            return size > 0 ? THING_SPACE + size / 4 : empty.applyAsInt(height);
        };
        return new Part(least + around + low, ANY_GROWTH, floor, (s, area) -> {
            int left = area.x() - form.pad();
            int width = area.width() + 2 * form.pad();
            int size = thing.applyAsInt(area.height());
            for (int i = 0; size > 0 && i < things.size(); i++) {
                int x = left + (2 * i + 1) * width / (2 * things.size()) - size / 2;
                ShopArt.item(s.graphics(), font, things.get(i), x, area.bottom() - THING_SPACE - size, (float) size / ITEM, 0, 0);
            }
            int taken = size > 0 ? size + THING_SPACE : empty.applyAsInt(area.height());
            words.draw(s, new Rect(area.x(), area.y() + form.space(), area.width(), area.height() - taken - around));
        });
    }

    /** The largest size that leaves the words what they want and at least half of the height; 0 when none does. */
    private static int thingSize(int height, int wanted, IntUnaryOperator largestThing) {
        for (float scale : THING_SCALES) {
            int size = Math.round(ITEM * scale);
            int words = height - size - THING_SPACE;
            if (words >= Math.max(wanted, height / 2) && size <= largestThing.applyAsInt(words)) {
                return size;
            }
        }
        return 0;
    }

    /** What this kind of event is about, not what the player has. */
    private List<ItemStack> things() {
        List<String> names = switch (HubData.string(events, "id")) {
            case "fishing_derby" -> List.of("minecraft:tropical_fish", "minecraft:cod", "minecraft:salmon");
            case "type_catch_contest" -> List.of("cobblemon:ultra_ball", "cobblemon:poke_ball", "cobblemon:great_ball");
            case "battle_blitz" -> List.of("cobblemon:poke_ball", "minecraft:iron_sword", "cobblemon:great_ball");
            case "apricorn_harvest" -> List.of("cobblemon:yellow_apricorn", "cobblemon:red_apricorn", "cobblemon:blue_apricorn");
            default -> List.of();
        };
        return names.stream().map(Pictures::item).filter(stack -> !stack.isEmpty()).toList();
    }

    /** An event without a button and without an answer box shows how it works in their place. */
    private boolean howIsControl() {
        return !finished && !EventsView.quiz(events) && !EventsView.canSubmit(events);
    }

    private Part bigControls(int inner) {
        int ownWidth = own.isEmpty() ? 0 : Math.clamp(PANEL_PAD * 3 + HEAD + own.stream().mapToInt(font::width).max().orElse(0),
                MIN_OWN, Math.max(MIN_OWN, inner * 2 / 5));
        int left = ownWidth == 0 ? inner : inner - ownWidth - 10;
        Part control = howIsControl() ? text(how, left, UiPalette.TEXT) : control(left, CONTROL, true);
        if (own.isEmpty()) {
            return control;
        }
        int height = Math.max(CONTROL, control.height());
        return Part.of(height, (s, area) -> {
            boolean alone = control.height() == 0;
            Rect box = alone ? area : new Rect(area.right() - ownWidth, area.y(), ownWidth, height);
            ShopArt.panel(s.graphics(), box, UiPalette.BACKDROP, 0);
            own(s.graphics(), new Rect(box.x() + PANEL_PAD, box.y(), box.width() - 2 * PANEL_PAD, height));
            if (!alone) {
                int spare = howIsControl() ? height - control.height() : 0;
                control.painter().draw(s, new Rect(area.x(), area.y() + spare / 2, left, height - spare));
            }
        });
    }

    private Part smallControls(int inner) {
        return control(inner, SMALL_CONTROL, !statusInFoot(inner));
    }

    /** The answer box, that the player is done or the button that hands items in. */
    private Part control(int width, int height, boolean status) {
        if (answer.open()) {
            return Part.of(status ? AnswerBox.HEIGHT + STATUS : AnswerBox.HEIGHT, (s, area) -> {
                answerRow(s, area);
                if (status) {
                    status(s.graphics(), area.x(), area.y() + AnswerBox.HEIGHT + STATUS - GLYPH, area.width());
                }
            });
        }
        if (finished) {
            return completed(REACHED_REWARD, width, height);
        }
        if (EventsView.quiz(events) && EventsView.reached(events)) {
            return completed("Right! Your reward comes when the round ends.", width, height);
        }
        if (!EventsView.canSubmit(events)) {
            return Part.NONE;
        }
        Look look = EventsView.reached(events) ? Look.QUIET : Look.PRIMARY;
        return Part.of(height, (s, area) -> {
            ShopArt.button(s.graphics(), font, area, null, List.of(SUBMIT, "Hand in"), look, s.pointed(area));
            s.hit(area, SUBMIT, howTip, () -> s.action("event_submit", ""));
        });
    }

    private Part completed(String message, int width, int height) {
        int left = 2 * PANEL_PAD + Icon.CHECK.width();
        Lines lines = new Lines(1, wrap(message, width - left - PANEL_PAD));
        return Part.of(Math.max(height, lines.height() + PANEL_PAD), (s, area) -> {
            GuiGraphics g = s.graphics();
            ShopArt.panel(g, area, UiPalette.DONE_FILL, UiPalette.GREEN);
            ShopArt.icon(g, Icon.CHECK, area.x() + PANEL_PAD, area.y() + (area.height() - Icon.CHECK.height()) / 2, 1, UiPalette.GREEN);
            lines(g, lines, area.x() + left, area.y() + (area.height() - lines.height()) / 2, UiPalette.TEXT);
        });
    }

    private void answerRow(BetterUiScreen s, Rect area) {
        int send = font.width(SEND) + 2 * PANEL_PAD;
        answer.draw(s, area.x(), area.y(), area.width() - send - SLOT_PAD);
        Rect button = new Rect(area.right() - send, area.y(), send, AnswerBox.HEIGHT);
        Ui.button(s.graphics(), font, button, null, List.of(SEND), answer.waiting() ? Look.OFF : Look.PRIMARY, s.pointed(button));
        s.hit(button, SEND, howTip, () -> answer.send(s));
    }

    private void status(GuiGraphics g, int x, int y, int width) {
        JsonObject last = HubData.section(events, "answer");
        boolean wrong = !answer.waiting() && HubData.string(last, "result").equals("wrong");
        String status = EventsView.answerStatus(events, answer.waiting());
        ShopArt.text(g, font, status, x, y, 1, wrong ? UiPalette.RED : UiPalette.TEXT);
        double count = HubData.number(last, "count").orElse(0);
        String tries = HubData.amount(count) + " tries";
        if (count > 1 && font.width(status) + PANEL_PAD + font.width(tries) <= width) {
            right(g, tries, x + width, y, 1, UiPalette.MUTED);
        }
    }

    private boolean statusInFoot(int inner) {
        return Stream.of(true, false).allMatch(waiting -> font.width(EventsView.answerStatus(events, waiting)) <= footRoom(inner));
    }

    private static int toggleWidth(int inner) {
        return Math.min(TOGGLE_WIDTH, inner / 2);
    }

    private static int footRoom(int inner) {
        return inner - toggleWidth(inner) - PANEL_PAD;
    }

    private Part foot(int inner) {
        boolean status = answer.open() && statusInFoot(inner);
        int height = own.isEmpty() ? TOGGLE_HEIGHT : FOOT;
        return Part.of(height, (s, area) -> {
            Rect left = new Rect(area.x(), area.y(), footRoom(inner), height);
            if (status) {
                status(s.graphics(), left.x(), left.y() + (height - GLYPH) / 2, left.width());
            } else if (!own.isEmpty()) {
                own(s.graphics(), left);
            }
            toggle(s, new Rect(area.right() - toggleWidth(inner), area.y() + (height - TOGGLE_HEIGHT) / 2, toggleWidth(inner), TOGGLE_HEIGHT));
        });
    }

    private Part bottom(int inner, String beside) {
        Lines lines = new Lines(1, wrap(beside, inner - TOGGLE_WIDTH - 12));
        return Part.of(Math.max(TOGGLE_HEIGHT, lines.height()), (s, area) -> {
            lines(s.graphics(), lines, area.x(), area.y() + (area.height() - lines.height()) / 2, UiPalette.TEXT);
            toggle(s, new Rect(area.right() - TOGGLE_WIDTH, area.y() + (area.height() - TOGGLE_HEIGHT) / 2, TOGGLE_WIDTH, TOGGLE_HEIGHT));
        });
    }

    private void toggle(BetterUiScreen s, Rect area) {
        String state = switch (HubData.string(events, "bossbar")) {
            case "true" -> "ON";
            case "false" -> "OFF";
            default -> "";
        };
        boolean known = !state.isEmpty();
        String now = state.toLowerCase(Locale.ROOT);
        List<String> shown = known ? List.of(BAR + ": " + now, "BossBar [" + state + "]") : List.of(BAR, "BossBar");
        Ui.button(s.graphics(), font, area, Icon.EYE, shown, Look.QUIET, s.pointed(area));
        s.hit(area, BAR, known ? List.of("It is " + now + " now", BAR_TIP) : List.of(BAR_TIP), () -> s.action("event_toggle_bossbar", ""));
    }

    private void own(GuiGraphics g, Rect area) {
        String points = own.getFirst();
        String place = own.getLast();
        int text = Math.max(font.width(points), font.width(place));
        boolean head = HEAD + PANEL_PAD + text <= area.width();
        int x = head ? area.x() + HEAD + PANEL_PAD : area.x();
        int step = area.height() >= CONTROL ? 13 : NAME_LINE;
        int y = area.y() + (area.height() - step - GLYPH) / 2;
        if (head) {
            LocalPlayer player = Minecraft.getInstance().player;
            ShopArt.head(g, font, player == null ? "" : player.getGameProfile().getName(), area.x(), area.y() + (area.height() - HEAD) / 2, HEAD);
        }
        ShopArt.text(g, font, points, x, y, 1, UiPalette.TEXT);
        ShopArt.text(g, font, place, x, y + step, 1, HubData.number(events, "rank").orElse(0) > 0 ? UiPalette.GOLD : UiPalette.MUTED);
    }

    private Plan idle() {
        return new Plan(idle.form(), List.of(new Part(idle.height(), ANY_GROWTH, idle::floor, (s, area) -> {
            GuiGraphics g = s.graphics();
            OptionalDouble next = HubData.number(events, "next");
            Rect clock = idle.clock(area);
            int middle = clock.width() / 2;
            ShopArt.glow(g, clock.x() + middle, clock.y() + middle, middle + idle.form().pad() - 1, UiPalette.TEXT);
            ShopArt.item(g, font, new ItemStack(Items.CLOCK), clock.x() + 1, clock.y() + 1, CLOCK_SCALE, 0, 0);
            if (next.isEmpty()) {
                nothingPlanned(g, idle.words(area));
            } else {
                countdown(g, idle.words(area), time(next));
            }
            toggle(s, idle.button(area));
        })), 1);
    }

    private void countdown(GuiGraphics g, Rect words, String time) {
        Lines label = fitted("Next event in", words.width(), 1);
        Lines digits = fitted(time, words.width(), COUNTDOWN_SCALES);
        int height = label.height() + PANEL_PAD + digits.height();
        int y = words.y() + (words.height() - height) / 2;
        veil(g, new Rect(words.x(), y, Math.max(width(label), width(digits)), height), idle.form().pad());
        lines(g, label, words.x(), y, UiPalette.TEXT);
        lines(g, digits, words.x(), y + label.height() + PANEL_PAD, UiPalette.TEXT);
    }

    private void nothingPlanned(GuiGraphics g, Rect words) {
        Lines none = fitted("No event is running", words.width(), 2, 1.5F, 1);
        int y = words.y() + (words.height() - none.height()) / 2;
        veil(g, new Rect(words.x(), y, width(none), none.height()), idle.form().pad());
        lines(g, none, words.x(), y, UiPalette.TEXT);
    }

    private static List<String> sentences(String value) {
        return value.isEmpty() ? List.of() : List.of(value.split("(?<=[.!?]) +"));
    }

    private Lines fitted(String value, int room, float... largestFirst) {
        float scale = ShopArt.scaleFor(font, value, room, largestFirst);
        return scale > 0 ? new Lines(scale, List.of(value)) : new Lines(1, wrap(value, room));
    }

    private List<String> wrap(String value, int width) {
        return value.isEmpty() ? List.of()
                : font.getSplitter().splitLines(value, Math.max(1, width), Style.EMPTY).stream().map(FormattedText::getString).toList();
    }

    private int width(Lines lines) {
        return Math.round(lines.lines().stream().mapToInt(font::width).max().orElse(0) * lines.scale());
    }

    private static Rect around(int middle, int y, int width, int height) {
        return new Rect(middle - width / 2, y, width, height);
    }

    private void lines(GuiGraphics g, List<String> lines, int x, int y, int color) {
        lines(g, new Lines(1, lines), x, y, color);
    }

    private void lines(GuiGraphics g, Lines lines, int x, int y, int color) {
        for (int i = 0; i < lines.lines().size(); i++) {
            ShopArt.text(g, font, lines.lines().get(i), x, y + Math.round(i * LINE * lines.scale()), lines.scale(), color);
        }
    }

    private void centered(GuiGraphics g, Lines lines, int middle, int y, int color) {
        for (int i = 0; i < lines.lines().size(); i++) {
            centered(g, lines.lines().get(i), middle, y + Math.round(i * LINE * lines.scale()), lines.scale(), color);
        }
    }

    private void centered(GuiGraphics g, String value, int middle, int y, float scale, int color) {
        ShopArt.text(g, font, value, middle - Math.round(font.width(value) * scale / 2), y, scale, color);
    }

    private void right(GuiGraphics g, String value, int right, int y, float scale, int color) {
        ShopArt.text(g, font, value, right - Math.round(font.width(value) * scale), y, scale, color);
    }
}
