package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import java.util.function.IntUnaryOperator;
import java.util.function.LongSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.component.DataComponents;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/** The wardrobe: cosmetics are tried on locally, and only the button under the character changes anything on the server. */
final class DressRoom {
    /** The server swallows a second click this shortly after the first one, so the button waits as long. */
    static final long CONFIRM_HOLD = 300;
    static final int SAMPLE_LINES = 3;
    private static final int CARD_PAD = 6;
    private static final String ELLIPSIS = "...";
    private static final int NONE = -1;
    private static final int OPTIONS = -2;
    private static final int MESSAGES = -3;
    private static final int ACTION = -4;
    private static final int CLOSE = -5;
    private static final int FIRST_MESSAGE = 4;
    private static final int LAST_MESSAGE = 6;
    private static final int LEVEL_UP = 7;
    private static final int FIRST_CARD = 9;
    private static final int LAST_CARD = 44;
    private static final int PREVIOUS_PAGE = 45;
    private static final int NEXT_PAGE = 53;
    private static final int FIRST_TOGGLE = 48;
    private static final int LAST_TOGGLE = 51;
    private static final int SCROLL_STEP = (DressLayout.CARD_HEIGHT + DressLayout.GAP) / 2;
    private static final List<Tab> TABS = List.of(new Tab(WardrobeModel.TITLE, "Title"), new Tab(WardrobeModel.BADGE, "Badge"),
            new Tab(WardrobeModel.NAME_GRADIENT, "Name"), new Tab(WardrobeModel.TRAIL, "Trail"),
            new Tab(MESSAGES, "Msgs"), new Tab(LEVEL_UP, "Level"), new Tab(WardrobeModel.CHAT_COLOR, "Chat"),
            new Tab(WardrobeModel.NAME_PLATE, "Plate"));
    private static final List<String> MESSAGE_LABELS = List.of("Join", "Leave", "Death");
    private static final Pattern PAGE = Pattern.compile("Page (\\d{1,9}) / (\\d{1,9})");
    private static final Pattern INSTRUCTION = Pattern.compile("(?i)(?:(.+) - )?click .+");

    private record Tab(int id, String label) {
    }

    private record Target(int id, Rect area, String label) {
    }

    private final WardrobeModel model = new WardrobeModel();
    private final LongSupplier clock;
    private final Consumer<String> narrator;
    private final Map<Integer, MenuEntry> entries = new HashMap<>();
    private List<MenuEntry> all = List.of();
    private List<MenuEntry> toggles = List.of();
    private IntFunction<ItemStack> stacks = slot -> ItemStack.EMPTY;
    private DressLayout layout = DressLayout.of(new Rect(0, 0, 0, 0), false, false, 0, 0);
    private int category = NONE;
    private String query = "";
    private String page = "";
    private double scroll;
    private boolean drawerOpen;
    private int focus = NONE;
    private int armed = NONE;
    private long armedAt;
    @Nullable
    private Component nameplate;
    private String nameplateRank = "";
    @Nullable
    private WardrobeModel.ChatSample chatSample;
    @Nullable
    private GuiParticles.Burst burst;

    DressRoom() {
        this(Util::getMillis, text -> Minecraft.getInstance().getNarrator().sayNow(text));
    }

    DressRoom(LongSupplier clock, Consumer<String> narrator) {
        this.clock = clock;
        this.narrator = narrator;
    }

    void update(Rect content, List<MenuEntry> entries, IntFunction<ItemStack> stacks, String query) {
        all = List.copyOf(entries);
        this.stacks = stacks;
        this.entries.clear();
        all.forEach(entry -> this.entries.put(entry.slot(), entry));
        toggles = all.stream().filter(entry -> isToggle(entry.slot())).toList();

        int openCategory = WardrobeModel.category(all, stacks);
        String openPage = pageLabel();
        boolean sameView = openCategory == category && openPage.equals(page) && query.equals(this.query);
        category = openCategory;
        page = openPage;
        this.query = query;
        model.update(all, category, query);
        nameplate = null;
        burst = model.selected() == null ? null : burst;

        boolean paged = this.entries.containsKey(PREVIOUS_PAGE) || this.entries.containsKey(NEXT_PAGE);
        layout = DressLayout.of(content, isMessage(category), paged, model.items().size(), toggles.size());
        scroll = sameView ? layout.limit(scroll) : 0;
        drawerOpen &= !toggles.isEmpty();
        if (isCard(focus) ? cardIndex(focus) < 0 : targets().stream().noneMatch(target -> target.id() == focus)) {
            focus = NONE;
        }
        arm();
    }

    DressLayout layout() {
        return layout;
    }

    WardrobeModel model() {
        return model;
    }

    double scrolled() {
        return scroll;
    }

    /** The fireworks of the level up effect that was selected last, or null while there are none to show. */
    @Nullable
    GuiParticles.Burst burst() {
        return burst;
    }

    /** The particle around the character: the pointed trail, else the selected one, else the equipped one. */
    String trail(int pointed, HeaderStats stats) {
        // Repeated for every frame, so a late snapshot cannot replace what the open page shows.
        model.equippedTrail().ifPresent(EquippedTrail::observe);
        return model.trail(pointed).orElseGet(() -> WardrobeModel.particle(EquippedTrail.current(stats.trailParticle())));
    }

    Rect searchArea() {
        return layout.search();
    }

    boolean drawerOpen() {
        return drawerOpen;
    }

    /** The server slot to click, or -1 when the click was handled here. */
    int click(double x, double y, int button) {
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return NONE;
        }
        focus = NONE;
        Target target = at(x, y);
        if (target != null) {
            return press(target.id());
        }
        if (drawerOpen) {
            drawerOpen = layout.drawer().contains(x, y);
        } else if (layout.track().contains(x, y)) {
            scroll = layout.scrollAt(y);
        }
        return NONE;
    }

    /** The server slot to click for the focused control or else the previewed cosmetic, or -1. */
    int enter() {
        WardrobeModel.Item selected = model.selected();
        if (focus == NONE || selected != null && selected.entry().slot() == focus) {
            return drawerOpen ? NONE : commit();
        }
        int slot = press(focus);
        if (drawerOpen && focus == OPTIONS) {
            focus(toggles.getFirst().slot());
        }
        return slot;
    }

    boolean escape() {
        if (!drawerOpen) {
            return false;
        }
        closeDrawer();
        return true;
    }

    boolean scroll(double amount) {
        if (drawerOpen) {
            return true;
        }
        scroll = layout.limit(scroll - amount * SCROLL_STEP);
        return layout.maxScroll() > 0;
    }

    boolean key(int keyCode) {
        switch (keyCode) {
            case GLFW.GLFW_KEY_LEFT -> move(-1, 0);
            case GLFW.GLFW_KEY_RIGHT -> move(1, 0);
            case GLFW.GLFW_KEY_UP -> move(0, -1);
            case GLFW.GLFW_KEY_DOWN -> move(0, 1);
            default -> {
                return false;
            }
        }
        return true;
    }

    void draw(GuiGraphics g, Font font, int mouseX, int mouseY, HeaderStats stats) {
        if (nameplate == null || !nameplateRank.equals(stats.rankPrefix())) {
            nameplateRank = stats.rankPrefix();
            String username = Minecraft.getInstance().getUser().getName();
            nameplate = model.nameplate(all, stacks, nameplateRank, username);
            chatSample = model.chatSample(all, stacks, username);
        }
        new Painter(g, UiFonts.select(font), mouseX, mouseY).draw(stats);
    }

    private int press(int id) {
        if (isCard(id)) {
            preview(id);
            return NONE;
        }
        return switch (id) {
            case OPTIONS -> {
                drawerOpen = true;
                yield NONE;
            }
            case CLOSE -> {
                closeDrawer();
                yield NONE;
            }
            case ACTION -> commit();
            default -> {
                int slot = serverSlot(id);
                yield slot == category ? NONE : slot;
            }
        };
    }

    private int commit() {
        return hold() < 1 ? NONE : model.actionSlot();
    }

    // How far the wait before a purchase can be confirmed has come; 1 when there is nothing to wait for.
    private double hold() {
        WardrobeModel.Item selected = model.selected();
        if (selected == null || !selected.confirmed()) {
            return 1;
        }
        return Math.clamp((clock.getAsLong() - armedAt) / (double) CONFIRM_HOLD, 0, 1);
    }

    private void arm() {
        int confirming = model.items().stream().filter(WardrobeModel.Item::confirmed).findFirst()
                .map(item -> item.entry().slot()).orElse(NONE);
        if (confirming != armed) {
            armed = confirming;
            armedAt = clock.getAsLong();
        }
    }

    private void preview(int slot) {
        model.preview(slot);
        nameplate = null;
        int[] colors = category == LEVEL_UP ? fireworks(stacks.apply(slot)) : new int[0];
        burst = colors.length == 0 ? null : new GuiParticles.Burst(clock.getAsLong(), colors);
    }

    // Keyboard users return to the button that opened the popup.
    private void closeDrawer() {
        drawerOpen = false;
        focus = focus == NONE ? NONE : OPTIONS;
    }

    private void move(int dx, int dy) {
        List<Target> targets = targets();
        WardrobeModel.Item selected = model.selected();
        int origin = focus == NONE && !drawerOpen && selected != null ? selected.entry().slot() : focus;
        int next;
        if (origin == NONE) {
            next = targets.stream().map(Target::id).filter(id -> isCard(id) || isToggle(id)).findFirst()
                    .orElse(targets.isEmpty() ? NONE : targets.getFirst().id());
        } else if (isCard(origin)) {
            int index = cardIndex(origin);
            int neighbour = neighbour(index, dx, dy);
            List<Target> controls = targets.stream().filter(target -> !isCard(target.id())).toList();
            next = neighbour >= 0 ? model.items().get(neighbour).entry().slot() : nearest(controls, layout.card(index, scroll), dx, dy);
        } else {
            next = targets.stream().filter(target -> target.id() == origin).findFirst()
                    .map(target -> nearest(targets, target.area(), dx, dy)).orElse(NONE);
        }
        if (next != NONE) {
            focus(next);
        }
    }

    private void focus(int id) {
        focus = id;
        if (!isCard(id)) {
            targets().stream().filter(target -> target.id() == id).findFirst().ifPresent(target -> narrator.accept(target.label()));
            return;
        }
        preview(id);
        scroll = layout.reveal(cardIndex(id), scroll);
        WardrobeModel.Item item = model.selected();
        String message = isMessage(category) ? ", " + MenuPainter.clean(item.entry().lore().lines().findFirst().orElse("")) : "";
        narrator.accept(MenuPainter.clean(item.entry().name()) + message + ", " + status(item)
                + (item.enabled() ? ", " + item.action() : ""));
    }

    // Reads on to the next row, but leaves for the rail at the left edge.
    private int neighbour(int index, int dx, int dy) {
        int count = model.items().size();
        int columns = layout.columns();
        if (dx < 0) {
            return index % columns == 0 ? NONE : index - 1;
        }
        if (dx > 0) {
            return index + 1 < count ? index + 1 : NONE;
        }
        if (dy < 0) {
            return index < columns ? NONE : index - columns;
        }
        boolean lastRow = index / columns == (count - 1) / columns;
        return lastRow ? NONE : Math.min(index + columns, count - 1);
    }

    // Up and down stay within the stage, the rail or the grid; left and right cross them.
    private int nearest(List<Target> targets, Rect from, int dx, int dy) {
        int best = NONE;
        int lowest = Integer.MAX_VALUE;
        for (Target target : targets) {
            Rect to = target.area();
            int forward;
            if (dx != 0) {
                forward = dx > 0 ? to.x() - from.right() : from.x() - to.right();
            } else {
                forward = dy > 0 ? to.y() - from.bottom() : from.y() - to.bottom();
            }
            int sideways = dx != 0 ? distance(from.y(), from.bottom(), to.y(), to.bottom())
                    : distance(from.x(), from.right(), to.x(), to.right());
            int cost = forward + 3 * sideways;
            if (forward >= 0 && cost < lowest && (dx != 0 || column(from) == column(to))) {
                lowest = cost;
                best = target.id();
            }
        }
        return best;
    }

    private int column(Rect area) {
        return area.right() <= layout.stage().right() ? 0 : area.right() <= layout.options().right() ? 1 : 2;
    }

    private static int distance(int start, int end, int otherStart, int otherEnd) {
        return Math.max(0, Math.max(start, otherStart) - Math.min(end, otherEnd));
    }

    @Nullable
    private Target at(double x, double y) {
        return targets().stream().filter(target -> target.area().contains(x, y)).findFirst().orElse(null);
    }

    // Everything that can be pressed right now; the popup takes over while it is open.
    private List<Target> targets() {
        List<Target> targets = new ArrayList<>();
        if (drawerOpen) {
            targets.add(new Target(CLOSE, layout.close(), "Close"));
            for (int i = 0; i < toggles.size(); i++) {
                targets.add(new Target(toggles.get(i).slot(), layout.toggles().get(i), MenuPainter.clean(toggles.get(i).name())));
            }
            return targets;
        }
        for (int i = 0; i < TABS.size(); i++) {
            int slot = serverSlot(TABS.get(i).id());
            if (slot != NONE) {
                String label = TABS.get(i).id() == MESSAGES ? "Messages" : MenuPainter.clean(entries.get(slot).name());
                targets.add(new Target(TABS.get(i).id(), layout.tabs().get(i), label));
            }
        }
        if (!toggles.isEmpty()) {
            targets.add(new Target(OPTIONS, layout.options(), "Display options"));
        }
        for (int i = 0; i < layout.messages().size(); i++) {
            add(targets, FIRST_MESSAGE + i, layout.messages().get(i));
        }
        for (int i = 0; i < model.items().size(); i++) {
            Rect visible = layout.card(i, scroll).intersect(layout.cards());
            if (visible.width() > 0 && visible.height() > 0) {
                add(targets, model.items().get(i).entry().slot(), visible);
            }
        }
        add(targets, PREVIOUS_PAGE, layout.previous());
        add(targets, NEXT_PAGE, layout.next());
        if (model.actionSlot() != NONE) {
            targets.add(new Target(ACTION, layout.action(), model.selected().action()));
        }
        return targets;
    }

    private void add(List<Target> targets, int slot, Rect area) {
        MenuEntry entry = entries.get(slot);
        if (entry != null) {
            targets.add(new Target(slot, area, MenuPainter.clean(entry.name())));
        }
    }

    private int serverSlot(int id) {
        if (id != MESSAGES) {
            return entries.containsKey(id) ? id : NONE;
        }
        if (isMessage(category)) {
            return category;
        }
        return entries.keySet().stream().filter(DressRoom::isMessage).min(Integer::compare).orElse(NONE);
    }

    // The arrows name the page they lead to, and at least one of them exists when there is more than one page.
    private String pageLabel() {
        for (int slot : new int[]{PREVIOUS_PAGE, NEXT_PAGE}) {
            Matcher target = PAGE.matcher(entries.containsKey(slot) ? entries.get(slot).lore() : "");
            if (target.find()) {
                return Integer.parseInt(target.group(1)) + (slot == PREVIOUS_PAGE ? 1 : -1) + " / " + target.group(2);
            }
        }
        return "";
    }

    private int cardIndex(int slot) {
        List<WardrobeModel.Item> items = model.items();
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).entry().slot() == slot) {
                return i;
            }
        }
        return -1;
    }

    private static boolean isCard(int id) {
        return id >= FIRST_CARD && id <= LAST_CARD;
    }

    private static boolean isMessage(int id) {
        return id >= FIRST_MESSAGE && id <= LAST_MESSAGE;
    }

    private static boolean isToggle(int id) {
        return id >= FIRST_TOGGLE && id <= LAST_TOGGLE;
    }

    private static String status(WardrobeModel.Item item) {
        return switch (item.state()) {
            case EQUIPPED -> "Equipped";
            case OWNED -> "Owned";
            case BUYABLE -> item.price();
            case LOCKED -> item.action();
        };
    }

    private static List<Component> lore(ItemStack stack) {
        return stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines();
    }

    /** The colours of the firework swatches of a level up effect, empty when it has no fireworks. */
    static int[] fireworks(ItemStack effect) {
        List<Component> lore = lore(effect);
        return lore.size() < 2 ? new int[0]
                : Arrays.stream(WardrobeModel.swatches(lore.get(1))).map(color -> MenuPainter.alpha(color, 0xFF)).toArray();
    }

    /** Wraps a preview over at most the given number of lines; only what still does not fit ends in an ellipsis. */
    static List<FormattedText> wrap(StringSplitter splitter, Component text, int room, int limit) {
        List<FormattedText> lines = splitter.splitLines(text, room, Style.EMPTY);
        if (lines.size() <= limit) {
            return lines;
        }
        List<FormattedText> shown = new ArrayList<>(lines.subList(0, limit));
        int head = Math.max(0, room - (int) Math.ceil(splitter.stringWidth(ELLIPSIS)));
        FormattedText last = splitter.headByWidth(lines.get(limit - 1), head, Style.EMPTY);
        shown.set(limit - 1, FormattedText.composite(last, FormattedText.of(ELLIPSIS)));
        return shown;
    }

    /** Whether the preview of a title or badge reads the same as its name, so the card only needs the preview. */
    static boolean samplesItsName(int category, MenuEntry entry) {
        return (category == WardrobeModel.TITLE || category == WardrobeModel.BADGE)
                && MenuPainter.clean(entry.lore().lines().findFirst().orElse("")).equals(MenuPainter.clean(entry.name()));
    }

    /** The width a card leaves for its text. */
    static int textRoom(Rect card) {
        return Math.max(0, card.width() - 2 * CARD_PAD);
    }

    /** The tooltip of a cosmetic without the server's click instructions, which do not apply to the cards. */
    static List<Component> describe(ItemStack stack) {
        List<Component> lines = new ArrayList<>();
        lines.add(stack.getHoverName());
        for (Component line : lore(stack)) {
            Matcher instruction = INSTRUCTION.matcher(MenuPainter.clean(line.getString()));
            if (!instruction.matches()) {
                lines.add(line);
            } else if (instruction.group(1) != null) {
                lines.add(Component.literal(instruction.group(1)).withStyle(line.getStyle()));
            }
        }
        return lines;
    }

    private final class Painter {
        private static final int GLYPH = 8;
        private static final int LINE = 10;
        private static final int ICON = 16;
        private static final int PAD = CARD_PAD;
        private static final int LOCK = 7;
        private static final int ICON_GAP = 4;
        private static final int CHECK = 7;
        private static final int TAB_WITH_ICON = 30;
        private static final int DIMMED_Z = 200;
        private static final int DRAWER_Z = 250;
        private static final int SWITCH_WIDTH = 20;
        private static final int SWITCH_HEIGHT = 10;
        private static final int SHINE = 0x30FFFFFF;
        private static final int EFFECT_HEIGHT = 32;
        private static final int MARKER = 2;
        private static final int SAMPLE_MIDDLE = 22;

        private final GuiGraphics g;
        private final Font font;
        private final int mouseX;
        private final int mouseY;
        @Nullable
        private final Target hovered;

        Painter(GuiGraphics g, Font font, int mouseX, int mouseY) {
            this.g = g;
            this.font = font;
            this.mouseX = mouseX;
            this.mouseY = mouseY;
            hovered = at(mouseX, mouseY);
        }

        void draw(HeaderStats stats) {
            Rect stage = layout.stage();
            PlayerStage.render(g, stage.x(), stage.y(), stage.width(), stage.height(), mouseX, mouseY, nameplate,
                    trail(hovered == null ? NONE : hovered.id(), stats), burst);
            action();
            if (chatSample != null && (category == WardrobeModel.CHAT_COLOR || category == WardrobeModel.NAME_PLATE)) {
                chatLine(stage, chatSample);
            }
            rail();
            header();
            for (int i = 0; i < layout.messages().size(); i++) {
                if (entries.containsKey(FIRST_MESSAGE + i)) {
                    chip(FIRST_MESSAGE + i, layout.messages().get(i), MESSAGE_LABELS.get(i), category == FIRST_MESSAGE + i);
                }
            }
            cards();
            pager();
            if (drawerOpen) {
                drawer();
            } else if (hovered != null) {
                tooltip(hovered);
            } else if (isMessage(category) && isCard(focus)) {
                focusedMessage();
            }
        }

        private void action() {
            Rect area = layout.action();
            int room = area.width() - 2 * PAD;
            int textY = area.y() + (area.height() - GLYPH) / 2;
            WardrobeModel.Item item = model.selected();
            if (item == null) {
                UiPalette.tile(g, area.x(), area.y(), area.width(), area.height(), false);
                centered(pick(room, "Select a cosmetic", "Select one"), area, room, textY, UiPalette.DISABLED);
                return;
            }
            centered(MenuPainter.clean(item.entry().name()), area, area.width(), area.y() - 14, UiPalette.TEXT);
            String label = pick(room, item.action(), item.action().split(" · ")[0]);
            if (!item.enabled()) {
                UiPalette.tile(g, area.x(), area.y(), area.width(), area.height(), false);
                lock(besideIcon(label, area, room, textY, LOCK, UiPalette.MUTED), textY, UiPalette.MUTED);
                return;
            }
            double hold = hold();
            boolean filled = item.state() != WardrobeModel.State.EQUIPPED && hold == 1;
            UiPalette.tile(g, area.x(), area.y(), area.width(), area.height(), isHovered(ACTION));
            if (filled) {
                g.fill(area.x(), area.y(), area.right(), area.bottom(), UiPalette.CYAN);
                if (isHovered(ACTION)) {
                    g.fill(area.x(), area.y(), area.right(), area.bottom(), SHINE);
                }
            } else if (hold < 1) {
                int progress = (int) (area.width() * hold);
                g.fill(area.x(), area.y(), area.x() + progress, area.bottom(), MenuPainter.alpha(UiPalette.CYAN, 0x60));
            }
            // The button itself can be cyan, so its focus ring needs a gap.
            focusRing(ACTION, new Rect(area.x() - 2, area.y() - 2, area.width() + 4, area.height() + 4));
            centered(label, area, room, textY, filled ? UiPalette.BACKDROP : UiPalette.TEXT);
        }

        // The open chat tabs show their choice the way a chat line will.
        private void chatLine(Rect stage, WardrobeModel.ChatSample sample) {
            int room = stage.width() - 2 * PAD;
            int nameRoom = sample.plate().isPresent() ? room - NamePlates.EXTRA_WIDTH : room;
            FormattedText name = WardrobePreview.fit(font.getSplitter(), sample.name(), nameRoom);
            int nameWidth = font.width(name);
            int taken = sample.plate().isPresent() ? nameWidth + NamePlates.EXTRA_WIDTH : nameWidth;
            Component after = Component.literal(": ").append(sample.message());
            // Too little room cuts the message between two words.
            FormattedText message = font.getSplitter().splitLines(after, Math.max(1, room - taken), Style.EMPTY).getFirst();
            int x = stage.x() + (stage.width() - taken - font.width(message)) / 2;
            int y = layout.action().y() - 26;
            if (sample.plate().isPresent()) {
                NamePlates.Plate plate = sample.plate().get();
                NamePlates.frame(g, plate, x, y, nameWidth, 0xFF);
                FormattedCharSequence line = NamePlates.readable(Language.getInstance().getVisualOrder(name), plate);
                NamePlates.shadow(g, font, line, plate, x + NamePlates.TEXT_OFFSET, y, 0xFF);
                g.drawString(font, line, x + NamePlates.TEXT_OFFSET, y, UiPalette.TEXT, false);
            } else {
                g.drawString(font, Language.getInstance().getVisualOrder(name), x, y, UiPalette.TEXT);
            }
            g.drawString(font, Language.getInstance().getVisualOrder(message), x + taken, y, UiPalette.TEXT);
        }

        private void rail() {
            for (int i = 0; i < TABS.size(); i++) {
                Tab tab = TABS.get(i);
                int slot = serverSlot(tab.id());
                if (slot == NONE) {
                    continue;
                }
                Rect area = layout.tabs().get(i);
                boolean active = slot == category;
                railButton(tab.id(), area, tab.label(), active);
                if (area.height() >= TAB_WITH_ICON) {
                    icon(slot, area.x() + (area.width() - ICON) / 2, area.y() + 5);
                }
            }
            if (toggles.isEmpty()) {
                return;
            }
            Rect area = layout.options();
            railButton(OPTIONS, area, "Display", drawerOpen);
            if (area.height() >= TAB_WITH_ICON) {
                sliders(area.x() + (area.width() - 14) / 2, area.y() + 7);
            }
        }

        private void railButton(int id, Rect area, String label, boolean active) {
            if (active || isHovered(id)) {
                UiPalette.tile(g, area.x(), area.y(), area.width(), area.height(), true);
            }
            if (active) {
                g.fill(area.x(), area.y(), area.x() + MARKER, area.bottom(), UiPalette.CYAN);
            }
            focusRing(id, area);
            int textY = area.height() >= TAB_WITH_ICON ? area.bottom() - GLYPH - 5 : area.y() + (area.height() - GLYPH) / 2;
            centered(label, area, area.width() - 4, textY, active ? UiPalette.TEXT : UiPalette.MUTED);
        }

        private void sliders(int x, int y) {
            for (int i = 0; i < 3; i++) {
                int knob = x + (i == 1 ? 3 : 8);
                g.fill(x, y + 5 * i + 1, x + 14, y + 5 * i + 2, UiPalette.DISABLED);
                g.fill(knob, y + 5 * i, knob + 3, y + 5 * i + 3, UiPalette.TEXT);
            }
        }

        private void header() {
            Rect search = layout.search();
            UiPalette.tile(g, search.x(), search.y(), search.width(), search.height(), false);
            if (all.isEmpty()) {
                return;
            }
            Rect owned = layout.owned();
            String ratio = model.owned() + "/" + model.total();
            String label = pick(owned.width(), page.isEmpty() ? "Owned " + ratio : ratio + " on page", ratio);
            int left = Math.max(owned.x(), owned.right() - font.width(label));
            text(label, left, owned.width(), owned.y() + (owned.height() - GLYPH) / 2, UiPalette.MUTED);
        }

        private void chip(int id, Rect area, String label, boolean active) {
            UiPalette.tile(g, area.x(), area.y(), area.width(), area.height(), active || isHovered(id));
            if (active) {
                g.fill(area.x(), area.bottom() - MARKER, area.right(), area.bottom(), UiPalette.CYAN);
            }
            focusRing(id, area);
            centered(label, area, area.width() - 4, area.y() + (area.height() - GLYPH) / 2, active ? UiPalette.TEXT : UiPalette.MUTED);
        }

        private void cards() {
            Rect area = layout.cards();
            if (model.items().isEmpty()) {
                String notice = all.isEmpty() ? "Loading..." : model.total() == 0 ? "Nothing here yet" : "Nothing matches your search";
                centered(notice, area, area.width(), area.y() + (area.height() - GLYPH) / 2, UiPalette.MUTED);
                return;
            }
            g.enableScissor(area.x(), area.y(), area.right(), area.bottom());
            for (int i = 0; i < model.items().size(); i++) {
                Rect card = layout.card(i, scroll);
                if (card.intersect(area).height() > 0) {
                    card(model.items().get(i), card);
                }
            }
            g.disableScissor();
            Rect track = layout.track();
            Rect thumb = layout.thumb(scroll);
            g.fill(track.x(), track.y(), track.right(), track.bottom(), UiPalette.RAISED);
            g.fill(thumb.x(), thumb.y(), thumb.right(), thumb.bottom(), UiPalette.MUTED);
        }

        private void card(WardrobeModel.Item item, Rect area) {
            boolean selected = model.selected() == item;
            boolean locked = item.state() == WardrobeModel.State.LOCKED;
            boolean raised = selected || isHovered(item.entry().slot());
            UiPalette.tile(g, area.x(), area.y(), area.width(), area.height(), raised);
            if (selected) {
                g.renderOutline(area.x(), area.y(), area.width(), area.height(), UiPalette.CYAN);
            }
            int room = textRoom(area);
            if (samplesItsName(category, item.entry())) {
                sample(item.entry().slot(), new Rect(area.x(), area.y() + 2, area.width(), area.height()), room, locked);
                state(item, area, room, area.y() + 40);
                return;
            }
            if (category == WardrobeModel.TRAIL || category == LEVEL_UP) {
                effect(item.entry(), area, room, locked, raised ? UiPalette.HOVER : UiPalette.RAISED);
            } else if (category == WardrobeModel.NAME_PLATE) {
                plateSample(item.entry().slot(), area, room, locked);
            } else {
                sample(item.entry().slot(), area, room, locked);
            }
            centered(MenuPainter.clean(item.entry().name()), area, room, area.y() + 39, locked ? UiPalette.MUTED : UiPalette.TEXT);
            state(item, area, room, area.y() + 50);
        }

        private void state(WardrobeModel.Item item, Rect area, int room, int y) {
            String label = status(item);
            switch (item.state()) {
                case OWNED -> centered(label, area, room, y, UiPalette.MUTED);
                case BUYABLE -> centered(label, area, room, y, UiPalette.GOLD);
                case EQUIPPED -> check(besideIcon(label, area, room, y, CHECK, UiPalette.GREEN), y, UiPalette.GREEN);
                case LOCKED -> lock(besideIcon(label, area, room, y, LOCK, UiPalette.MUTED), y, UiPalette.MUTED);
            }
        }

        // Centres the label together with room for an icon before it, and returns where that icon goes.
        private int besideIcon(String label, Rect area, int room, int y, int icon, int color) {
            int taken = icon + ICON_GAP;
            int width = Math.min(font.width(label), Math.max(0, room - taken));
            int left = area.x() + (area.width() - width - taken) / 2;
            text(label, left + taken, width, y, color);
            return left;
        }

        private void effect(MenuEntry entry, Rect area, int room, boolean locked, int background) {
            String particle = category == WardrobeModel.TRAIL ? WardrobeModel.particle(entry) : "";
            Rect sample = new Rect(area.x() + PAD, area.y() + 4, room, EFFECT_HEIGHT);
            if (!particle.isEmpty() && GuiParticles.sample(g, particle, sample.x(), sample.y(), sample.width(), sample.height())) {
                dim(sample, locked, background);
                return;
            }
            Rect icon = new Rect(area.x() + (area.width() - ICON) / 2, area.y() + 8, ICON, ICON);
            icon(entry.slot(), icon.x(), icon.y());
            dim(icon, locked, background);
            List<Component> lore = lore(stacks.apply(entry.slot()));
            if (category == LEVEL_UP && lore.size() > 1) {
                sampleLine(WardrobePreview.fit(font.getSplitter(), lore.get(1), room), area, area.y() + 27, 1, locked);
            } else if (!particle.isEmpty()) {
                String name = particle.substring(particle.indexOf(':') + 1).replace('_', ' ');
                sampleLine(WardrobePreview.fit(font.getSplitter(), Component.literal(name), room), area, area.y() + 27, 1, locked);
            }
        }

        private void dim(Rect area, boolean locked, int background) {
            if (locked) {
                g.fill(area.x(), area.y(), area.right(), area.bottom(), DIMMED_Z, MenuPainter.alpha(background, 0xA0));
            }
        }

        private void plateSample(int slot, Rect area, int room, boolean locked) {
            List<Component> lore = lore(stacks.apply(slot));
            String username = Minecraft.getInstance().getUser().getName();
            NamePlates.Plate plate = lore.isEmpty() ? null : WardrobeModel.plate(lore.getFirst(), username).orElse(null);
            if (plate == null) {
                return;
            }
            // The shape is told by the plate's colors, so a locked one is greyed while drawing.
            IntUnaryOperator tone = locked ? Painter::grey : IntUnaryOperator.identity();
            FormattedText name = WardrobePreview.fit(font.getSplitter(), Component.literal(username), room - NamePlates.EXTRA_WIDTH);
            int width = font.width(name);
            int scale = 2 * (width + NamePlates.EXTRA_WIDTH) <= room ? 2 : 1;
            g.pose().pushPose();
            g.pose().translate(area.x() + (area.width() - scale * (width + NamePlates.EXTRA_WIDTH)) / 2, area.y() + 14, 0);
            g.pose().scale(scale, scale, 1);
            NamePlates.frame(g, plate, 0, 0, width, 0xFF, tone);
            FormattedCharSequence line = NamePlates.readable(Language.getInstance().getVisualOrder(name), plate);
            NamePlates.shadow(g, font, line, plate, NamePlates.TEXT_OFFSET, 0, 0xFF, tone);
            g.drawString(font, locked ? desaturated(line) : line, NamePlates.TEXT_OFFSET, 0, UiPalette.TEXT, false);
            g.pose().popPose();
        }

        private void sample(int slot, Rect area, int room, boolean locked) {
            List<Component> lore = lore(stacks.apply(slot));
            if (lore.isEmpty()) {
                return;
            }
            Component styled = lore.getFirst();
            if (!isMessage(category) && 2 * font.width(styled) <= room) {
                sampleLine(styled, area, area.y() + 14, 2, locked);
                return;
            }
            List<FormattedText> lines = wrap(font.getSplitter(), styled, room, SAMPLE_LINES);
            int top = area.y() + SAMPLE_MIDDLE - lines.size() * LINE / 2;
            for (int i = 0; i < lines.size(); i++) {
                sampleLine(lines.get(i), area, top + i * LINE, 1, locked);
            }
        }

        private void sampleLine(FormattedText text, Rect area, int y, int scale, boolean locked) {
            FormattedCharSequence line = Language.getInstance().getVisualOrder(text);
            g.pose().pushPose();
            g.pose().translate(area.x() + (area.width() - scale * font.width(text)) / 2, y, 0);
            g.pose().scale(scale, scale, 1);
            g.drawString(font, locked ? desaturated(line) : line, 0, 0, UiPalette.TEXT, false);
            g.pose().popPose();
        }

        private void pager() {
            if (entries.containsKey(PREVIOUS_PAGE)) {
                chip(PREVIOUS_PAGE, layout.previous(), pick(layout.previous().width() - 4, "‹ Prev", "‹"), false);
            }
            if (entries.containsKey(NEXT_PAGE)) {
                chip(NEXT_PAGE, layout.next(), pick(layout.next().width() - 4, "Next ›", "›"), false);
            }
            if (!page.isEmpty()) {
                Rect area = layout.page();
                centered(pick(area.width() - 4, "Page " + page, page), area, area.width() - 4, area.y() + (area.height() - GLYPH) / 2,
                        UiPalette.MUTED);
            }
        }

        private void drawer() {
            Rect area = layout.drawer();
            g.pose().pushPose();
            g.pose().translate(0, 0, DRAWER_Z);
            g.fill(layout.search().x(), layout.search().y(), layout.owned().right(), layout.stage().bottom(),
                    MenuPainter.alpha(UiPalette.BACKDROP, 0xA0));
            g.fillGradient(area.x(), area.y(), area.right(), area.bottom(), UiPalette.PANEL_TOP, UiPalette.PANEL_BOTTOM);
            g.renderOutline(area.x(), area.y(), area.width(), area.height(), UiPalette.BORDER);
            int titleRoom = layout.close().x() - area.x() - 2 * PAD;
            text(pick(titleRoom, "Display options", "Display"), area.x() + PAD, titleRoom, area.y() + 8, UiPalette.TEXT);
            chip(CLOSE, layout.close(), "✕", false);
            for (int i = 0; i < toggles.size(); i++) {
                toggle(toggles.get(i), layout.toggles().get(i));
            }
            g.pose().popPose();
        }

        private void toggle(MenuEntry entry, Rect area) {
            String name = MenuPainter.clean(entry.name());
            MenuLabels.Toggle toggle = MenuLabels.Toggle.parse(name);
            UiPalette.tile(g, area.x(), area.y(), area.width(), area.height(), isHovered(entry.slot()));
            focusRing(entry.slot(), area);
            int textY = area.y() + (area.height() - GLYPH) / 2;
            int room = area.width() - 2 * PAD;
            if (toggle == null) {
                text(name, area.x() + PAD, room, textY, UiPalette.TEXT);
                return;
            }
            text(toggle.label(), area.x() + PAD, room - SWITCH_WIDTH - 4, textY, UiPalette.TEXT);
            int left = area.right() - PAD - SWITCH_WIDTH;
            int top = area.y() + (area.height() - SWITCH_HEIGHT) / 2;
            int knob = toggle.on() ? left + SWITCH_WIDTH - SWITCH_HEIGHT : left;
            g.fill(left, top, left + SWITCH_WIDTH, top + SWITCH_HEIGHT, toggle.on() ? UiPalette.CYAN : UiPalette.DISABLED);
            g.fill(knob + 1, top + 1, knob + SWITCH_HEIGHT - 1, top + SWITCH_HEIGHT - 1, UiPalette.TEXT);
        }

        private void tooltip(Target target) {
            int id = target.id();
            List<Component> lines = new ArrayList<>();
            if (isCard(id)) {
                lines.addAll(describe(stacks.apply(id)));
                if (model.selected() == null || model.selected().entry().slot() != id) {
                    lines.add(Component.literal("Click to preview").withColor(UiPalette.MUTED & 0xFFFFFF));
                }
            } else if (id != ACTION || font.width(target.label()) > layout.action().width() - 2 * PAD) {
                lines.add(Component.literal(target.label()));
            }
            g.renderComponentTooltip(font, lines, mouseX, mouseY);
        }

        // The mouse shows every message in its tooltip; the keyboard only needs one for a message its card cuts off.
        private void focusedMessage() {
            Rect card = layout.card(cardIndex(focus), scroll);
            List<Component> lore = lore(stacks.apply(focus));
            if (lore.isEmpty() || card.intersect(layout.cards()).height() <= 0) {
                return;
            }
            if (font.getSplitter().splitLines(lore.getFirst(), textRoom(card), Style.EMPTY).size() > SAMPLE_LINES) {
                g.renderComponentTooltip(font, List.of(lore.getFirst()), card.x(), card.bottom() + 2 * LINE);
            }
        }

        private boolean isHovered(int id) {
            return hovered != null && hovered.id() == id;
        }

        private void focusRing(int id, Rect area) {
            if (focus == id) {
                g.renderOutline(area.x(), area.y(), area.width(), area.height(), UiPalette.CYAN);
            }
        }

        // The open tab glints on the server; here the cyan marker shows it.
        private void icon(int slot, int x, int y) {
            ItemStack icon = stacks.apply(slot).copy();
            if (!icon.isEmpty()) {
                icon.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, false);
                g.renderFakeItem(icon, x, y);
            }
        }

        private void lock(int left, int top, int color) {
            g.renderOutline(left + 1, top, LOCK - 2, 5, color);
            g.fill(left, top + 3, left + LOCK, top + 8, color);
            g.fill(left + 3, top + 4, left + 4, top + 6, UiPalette.BACKDROP);
        }

        private void check(int left, int top, int color) {
            for (int i = 0; i < CHECK; i++) {
                int y = top + (i <= 2 ? 3 + i : 7 - i);
                g.fill(left + i, y, left + i + 1, y + 2, color);
            }
        }

        private String pick(int room, String... labels) {
            for (String label : labels) {
                if (font.width(label) <= room) {
                    return label;
                }
            }
            return labels[labels.length - 1];
        }

        private void centered(String label, Rect area, int room, int y, int color) {
            int width = Math.min(font.width(label), room);
            text(label, area.x() + (area.width() - width) / 2, room, y, color);
        }

        private void text(String label, int x, int room, int y, int color) {
            FormattedText shown = WardrobePreview.fit(font.getSplitter(), Component.literal(label), room);
            g.drawString(font, Language.getInstance().getVisualOrder(shown), x, y, color, false);
        }

        private static int grey(int color) {
            int light = ((color >> 16 & 0xFF) * 30 + (color >> 8 & 0xFF) * 59 + (color & 0xFF) * 11) / 100;
            int grey = 0x30 + light * 0x60 / 0xFF;
            return grey << 16 | grey << 8 | grey;
        }

        private FormattedCharSequence desaturated(FormattedCharSequence text) {
            return sink -> text.accept((index, style, codePoint) -> {
                int color = style.getColor() == null ? UiPalette.TEXT : style.getColor().getValue();
                return sink.accept(index, style.withColor(grey(color)), codePoint);
            });
        }
    }
}
