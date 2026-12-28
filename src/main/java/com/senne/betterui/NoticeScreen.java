package com.senne.betterui;

import com.mojang.blaze3d.platform.InputConstants;
import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.ShopArt.Icon;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.component.FireworkExplosion;
import org.jetbrains.annotations.Nullable;

/** The notices that the player can turn off on the current server; the server keeps every choice. */
final class NoticeScreen extends Screen {
    private static final String KEY = "notices.betterui.";
    private static final String OFFLINE = "offline";
    private static final int GLYPH = 8;
    private static final int LINE_HEIGHT = 10;
    private static final int SCROLL_STEP = 24;
    private static final int PADDING = 8;
    private static final int SECTION_GAP = 4;
    private static final int ITEM = 16;
    private static final int OVER_ITEM_Z = 200;
    private static final int OFF_SHADE = 0x99;
    private static final int LARGE_PICTURE = 80;
    private static final int LARGE_HEADER = 40;

    private static final int KNOB = 6;
    private static final int KNOB_GAP = 3;
    private static final int SWITCH_HEIGHT = 14;
    private static final int ON_FILL = 0xFF17302A;

    private static final int NIGHT = 0xFF10203F;
    private static final int DUSK = 0xFF2F5F80;
    private static final int PINK = 0xFFFF6F9F;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int[] GROUND = {1, 1, 2, 2, 1, 1, 1, 1, 1, 1, 2, 2, 2, 2};
    private static final ResourceLocation GRASS = ResourceLocation.withDefaultNamespace("textures/block/grass_block_side.png");
    private static final ResourceLocation DIRT = ResourceLocation.withDefaultNamespace("textures/block/dirt.png");
    private static final int RAYS = 12;

    private static final int STRIPE = 19;
    private static final int YELLOW_CLOTH = 0xFFF9C629;
    private static final int WHITE_CLOTH = 0xFFE9ECEC;
    private static final int CLOTH_SHADE = 0x2D000000;

    private static final ItemStack BELL = new ItemStack(Items.BELL);
    private static final ItemStack BOTTLE = new ItemStack(Items.EXPERIENCE_BOTTLE);
    // Kinds that are not in here have a drawn picture, or else the bell.
    private static final Map<NoticeKind, ItemStack> ITEMS = items();
    private static final List<Fact> ALWAYS = List.of(new Fact(Icon.MAIL, "Private messages"), new Fact(Icon.CLOCK, "Restart warnings"),
            new Fact(Icon.COIN, "Refunds"), new Fact(Icon.CHECK, "Answers to your actions"));

    private final Screen parent;
    private final NoticeSync sync = ClientUi.noticeSync();
    private final List<NoticeRow> rows = new ArrayList<>();
    private final List<List<NoticeRow>> columns = new ArrayList<>();
    private Page page;
    private List<FormattedCharSequence> text = List.of();
    private Content content;
    private Layout layout;
    private QuietRow quietRow;
    private DoneButton done;
    private double scroll;
    private boolean draggingThumb;
    private double thumbGrab;

    /** What the list shows: rows, or a message when there are none. */
    private record Page(Set<NoticeKind> kinds, String text) {
    }

    /** Something that always stays on. */
    private record Fact(Icon icon, String text) {
    }

    private enum Shape {
        UP("...##...", "..####..", ".######.", "########", "...##...", "...##...", "...##..."),
        BUBBLE("#########", "#.......#", "#.#.#.#.#", "#.......#", "#########", "..##.....", "..#......"),
        SHIELD("#######", "#.....#", "#.....#", "#.....#", ".#...#.", "..#.#..", "...#...");

        private final int width;
        private final int height;
        private final List<Rect> dots = new ArrayList<>();

        Shape(String... lines) {
            width = lines[0].length();
            height = lines.length;
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    if (lines[y].charAt(x) == '#') {
                        dots.add(new Rect(x, y, 1, 1));
                    }
                }
            }
        }
    }

    /** The measures of the page, from the sketch down to the smallest window. */
    enum Size {
        FULL(3, 62, 346, 7, 26, 24, 110, 44, 100, 52, 40, 18),
        MEDIUM(3, 40, 285, 6, 22, 18, 70, 26, 44, 26, 26, 15),
        SMALL(2, 30, 0, 5, 22, 18, 70, 44, 44, 26, 26, 18),
        NARROW(1, 28, 0, 4, 22, 18, 50, 36, 36, 26, 26, 18);

        private static final int MAX_EVENTS = 120;
        private static final int MAX_LEVELS = 64;
        private static final int MAX_SHOP = 50;

        private final int columns;
        private final int quiet;
        // How much of the top is the switch; the rest says what is always on. 0 is all of it.
        private final int split;
        private final int gap;
        private final int row;
        private final int done;
        private final int doneWidth;
        private final int events;
        // The height of the picture when nothing stands below it.
        private final int eventsAlone;
        private final int levels;
        private final int shop;
        private final int other;

        Size(int columns, int quiet, int split, int gap, int row, int done, int doneWidth, int events, int eventsAlone, int levels,
                int shop, int other) {
            this.columns = columns;
            this.quiet = quiet;
            this.split = split;
            this.gap = gap;
            this.row = row;
            this.done = done;
            this.doneWidth = doneWidth;
            this.events = events;
            this.eventsAlone = eventsAlone;
            this.levels = levels;
            this.shop = shop;
            this.other = other;
        }

        static Size of(Rect room) {
            if (room.width() >= 630 && room.height() >= 340) {
                return FULL;
            }
            return room.width() >= 545 ? MEDIUM : room.width() >= 350 ? SMALL : NARROW;
        }

        private int header(NoticeKind.Group group) {
            return switch (group) {
                case EVENTS -> events;
                case LEVELS -> levels;
                case SHOP -> shop;
                case OTHER -> other;
            };
        }

        /** How far a header may grow to line up the bottoms of the columns. */
        private int maxHeader(NoticeKind.Group group) {
            return columns < 3 ? header(group) : switch (group) {
                case EVENTS -> MAX_EVENTS;
                case LEVELS -> MAX_LEVELS;
                case SHOP -> MAX_SHOP;
                case OTHER -> header(group);
            };
        }

        private int section(NoticeKind.Group group, int kinds) {
            return header(group) + kinds * row + 1;
        }
    }

    /** One group with its picture and its rows, measured from the top left of the list. */
    record Section(NoticeKind.Group group, List<NoticeKind> kinds, Rect box, int header, int rowHeight) {
        Rect row(int index) {
            return new Rect(box.x(), box.y() + header + index * rowHeight, box.width(), rowHeight);
        }
    }

    record Content(List<List<Section>> columns, int noteY, int height) {
        static Content of(Size size, int width, Set<NoticeKind> kinds, int noteHeight) {
            Map<NoticeKind.Group, List<NoticeKind>> groups = new EnumMap<>(NoticeKind.Group.class);
            kinds.stream().sorted().forEach(kind -> groups.computeIfAbsent(kind.group(), group -> new ArrayList<>()).add(kind));
            return of(size, width, groups, noteHeight);
        }

        /** The groups in the order of the page. */
        static Content of(Size size, int width, Map<NoticeKind.Group, List<NoticeKind>> groups, int noteHeight) {
            int count = Math.max(1, Math.min(size.columns, groups.size()));
            int columnWidth = (width - (count - 1) * size.gap) / count;
            int[] heights = new int[count];
            List<List<NoticeKind.Group>> stacked = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                stacked.add(new ArrayList<>());
            }
            groups.forEach((group, shown) -> {
                int shortest = 0;
                for (int i = 1; i < count; i++) {
                    // With equal columns the last one, but every column gets a group first.
                    if (heights[i] < heights[shortest] || heights[i] == heights[shortest] && heights[i] > 0) {
                        shortest = i;
                    }
                }
                heights[shortest] += (heights[shortest] == 0 ? 0 : SECTION_GAP) + size.section(group, shown.size());
                stacked.get(shortest).add(group);
            });
            int tallest = Arrays.stream(heights).max().orElse(0);
            if (stacked.getFirst().equals(List.of(NoticeKind.Group.EVENTS))) {
                tallest = Math.max(tallest, heights[0] + size.eventsAlone - size.events);
            }
            List<List<Section>> columns = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                List<Section> column = new ArrayList<>();
                int spare = tallest - heights[i];
                int y = 0;
                for (NoticeKind.Group group : stacked.get(i)) {
                    List<NoticeKind> shown = List.copyOf(groups.get(group));
                    int grown = Math.min(spare, size.maxHeader(group) - size.header(group));
                    spare -= grown;
                    Rect box = new Rect(i * (columnWidth + size.gap), y, columnWidth, size.section(group, shown.size()) + grown);
                    column.add(new Section(group, shown, box, size.header(group) + grown, size.row));
                    y = box.bottom() + SECTION_GAP;
                }
                columns.add(List.copyOf(column));
            }
            int noteY = tallest + SECTION_GAP;
            return new Content(List.copyOf(columns), noteY, noteHeight == 0 ? tallest : noteY + noteHeight);
        }
    }

    /** The band is the whole top of the page, and quiet the part of it that is a switch. */
    record Layout(Size size, Rect frame, Rect band, Rect quiet, HubLayout list, Rect done, Rect footer) {
        private static final int TRACK_WIDTH = 4;
        private static final int FOOTER_GAP = 10;

        static Layout of(int screenWidth, int screenHeight) {
            ModalShell shell = ModalShell.of(screenWidth, screenHeight);
            Rect frame = new Rect(shell.x(), shell.y(), shell.width(), shell.height());
            Rect room = shell.content();
            Size size = Size.of(room);
            Rect band = new Rect(room.x(), room.y(), room.width(), size.quiet);
            Rect done = new Rect(room.x(), room.bottom() - size.done, size.doneWidth, size.done);
            int top = band.bottom() + size.gap;
            Rect viewport = new Rect(room.x(), top, room.width(), done.y() - size.gap - top);
            Rect track = new Rect(viewport.right() + (frame.right() - viewport.right() - TRACK_WIDTH) / 2, viewport.y(),
                    TRACK_WIDTH, viewport.height());
            int footerX = done.right() + FOOTER_GAP;
            return new Layout(size, frame, band,
                    new Rect(band.x(), band.y(), size.split == 0 ? band.width() : size.split, band.height()),
                    new HubLayout(frame, viewport, track, room.width()), done,
                    new Rect(footerX, done.y(), room.right() - footerX, done.height()));
        }
    }

    NoticeScreen(Screen parent) {
        super(text("title"));
        this.parent = parent;
        sync.open();
    }

    private static Map<NoticeKind, ItemStack> items() {
        ItemStack star = new ItemStack(Items.FIREWORK_STAR);
        star.set(DataComponents.FIREWORK_EXPLOSION, new FireworkExplosion(FireworkExplosion.Shape.SMALL_BALL,
                IntList.of(UiPalette.GREEN & 0xFFFFFF), IntList.of(), false, false));
        ItemStack tunic = new ItemStack(Items.LEATHER_CHESTPLATE);
        tunic.set(DataComponents.DYED_COLOR, new DyedItemColor(0x8F5FE0, false));
        Map<NoticeKind, ItemStack> items = new EnumMap<>(NoticeKind.class);
        items.put(NoticeKind.EVENT_POPUP, BELL);
        items.put(NoticeKind.EVENT_FIREWORKS, new ItemStack(Items.FIREWORK_ROCKET));
        items.put(NoticeKind.LEVEL_EFFECTS, star);
        items.put(NoticeKind.LEVEL_UNLOCKS, tunic);
        items.put(NoticeKind.LEVEL_PLAYER_MESSAGES, new ItemStack(Items.OAK_DOOR));
        items.put(NoticeKind.SHOP_SALES, new ItemStack(Items.GOLD_INGOT));
        items.put(NoticeKind.SHOP_ORDERS, new ItemStack(Items.WRITABLE_BOOK));
        items.put(NoticeKind.INBOX_ITEMS, new ItemStack(Items.ENDER_CHEST));
        items.put(NoticeKind.GAMES_INVITE, new ItemStack(Items.CARROT_ON_A_STICK));
        items.put(NoticeKind.TRADE_REQUEST, new ItemStack(Items.EMERALD));
        items.put(NoticeKind.LIMITS_USAGE, new ItemStack(Items.HOPPER));
        return items;
    }

    // While this page is open, ClientUi leaves this to the page.
    @Override
    public void tick() {
        sync.tick(true);
        rebuildWhenChanged();
    }

    /** Only for another page, because the rows must keep the keyboard focus while switches change. */
    void rebuildWhenChanged() {
        if (!page.equals(currentPage())) {
            rebuildWidgets();
        }
    }

    private Page currentPage() {
        Set<NoticeKind> kinds = sync.shown().kinds().keySet();
        return new Page(kinds, kinds.isEmpty() ? message() : "always");
    }

    private String message() {
        if (minecraft.getConnection() == null) {
            return OFFLINE;
        }
        if (sync.answered() || !sync.reachable()) {
            return "unsupported";
        }
        return sync.silent() ? "no_answer" : "loading";
    }

    @Override
    protected void init() {
        page = currentPage();
        layout = Layout.of(width, height);
        // A wide page already says at the top what is always on.
        boolean said = !page.kinds().isEmpty() && layout.size().split > 0;
        text = said ? List.of() : SettingButton.font().split(text(page.text()), layout.band().width() - 2 * PADDING);
        content = Content.of(layout.size(), layout.list().viewport().width(), page.kinds(), text.size() * LINE_HEIGHT);

        quietRow = addRenderableWidget(new QuietRow());
        quietRow.active = !page.kinds().isEmpty();
        rows.clear();
        columns.clear();
        for (List<Section> sections : content.columns()) {
            List<NoticeRow> column = new ArrayList<>();
            for (Section section : sections) {
                for (int i = 0; i < section.kinds().size(); i++) {
                    column.add(new NoticeRow(section, i));
                }
            }
            columns.add(column);
            rows.addAll(column);
        }
        rows.sort(Comparator.comparing(row -> row.kind));
        // Not renderables, because the list draws its rows itself to clip them.
        rows.forEach(this::addWidget);
        done = addRenderableWidget(new DoneButton());
        scrollTo(scroll);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    // A paused world does not answer.
    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private boolean online() {
        return !page.text().equals(OFFLINE);
    }

    private void scrollTo(double target) {
        scroll = layout.list().clampScroll(target, content.height());
        int origin = layout.list().originY(scroll);
        rows.forEach(row -> row.setY(origin + row.area.y()));
    }

    @Override
    public void setFocused(@Nullable GuiEventListener listener) {
        super.setFocused(listener);
        if (listener instanceof NoticeRow row && minecraft.getLastInputType().isKeyboard()) {
            int view = layout.list().viewport().height();
            scrollTo(Math.min(row.top(), Math.max(scroll, row.bottom(view) - view)));
        }
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (minecraft.level == null) {
            renderPanorama(g, partialTick);
        }
        if (online()) {
            ModalShell shell = ModalShell.of(width, height);
            shell.draw(g, font, "", mouseX, mouseY);
            Rect gear = shell.settingsArea(SettingButton.font()::width);
            g.fill(gear.x(), gear.bottom() - 1, gear.right(), gear.bottom() + 1, UiPalette.CYAN);
        } else {
            drawFrame(g);
        }
        ShopArt.panel(g, layout.band(), UiPalette.RAISED, 0);
        if (layout.size().split > 0) {
            drawAlways(g);
        }
    }

    // Without the links of the top bar, because those all need a server.
    private void drawFrame(GuiGraphics g) {
        Rect frame = layout.frame();
        g.fill(0, 0, width, height, ModalShell.DIM);
        g.fillGradient(frame.x(), frame.y(), frame.right(), frame.bottom(), UiPalette.PANEL_TOP, UiPalette.PANEL_BOTTOM);
        g.renderOutline(frame.x(), frame.y(), frame.width(), frame.height(), UiPalette.BORDER);
        int line = frame.y() + ModalShell.NAV_HEIGHT;
        g.fill(frame.x() + 1, line - 1, frame.right() - 1, line, UiPalette.BORDER);
        SettingButton.drawText(g, title, layout.band().x(), SettingButton.centered(frame.y(), ModalShell.NAV_HEIGHT),
                layout.band().width(), UiPalette.TEXT);
    }

    private void drawAlways(GuiGraphics g) {
        Font font = SettingButton.font();
        boolean full = layout.size() == Size.FULL;
        Rect band = layout.band();
        int line = layout.quiet().right();
        int inset = full ? 9 : 5;
        g.fill(line, band.y() + inset, line + 1, band.bottom() - inset, UiPalette.BORDER);
        int left = line + (full ? 12 : PADDING);
        int top = band.y() + inset;
        int step = full ? 16 : 12;
        shape(g, Shape.SHIELD, left + 4, top + 3, UiPalette.GREEN);
        ShopArt.text(g, font, "Always on", left + 14, top, 1, UiPalette.GREEN);
        int second = 14 + PADDING + Math.max(font.width(ALWAYS.get(0).text()), font.width(ALWAYS.get(1).text()));
        for (int i = 0; i < ALWAYS.size(); i++) {
            Fact fact = ALWAYS.get(i);
            int x = left + i / 2 * second;
            int y = top + (1 + i % 2) * step;
            ShopArt.icon(g, fact.icon(), x, y, 1, UiPalette.MUTED);
            ShopArt.text(g, font, fact.text(), x + 14, y, 1, UiPalette.TEXT);
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        if (getFocused() == quietRow) {
            SettingButton.outlineFocused(g, quietRow);
        }
        Rect view = layout.list().viewport();
        g.enableScissor(view.x(), view.y(), view.right(), view.bottom());
        if (rows.isEmpty()) {
            ShopArt.panel(g, view, UiPalette.RAISED, 0);
            int color = page.text().equals("no_answer") ? UiPalette.RED : UiPalette.TEXT;
            drawLines(g, view.y() + (view.height() - text.size() * LINE_HEIGHT) / 2, color);
        } else {
            drawList(g, mouseX, mouseY, partialTick);
        }
        g.disableScissor();
        drawFooter(g);
        drawScrollbar(g, mouseX, mouseY);
    }

    private void drawList(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Rect view = layout.list().viewport();
        int origin = layout.list().originY(scroll);
        for (List<Section> sections : content.columns()) {
            for (Section section : sections) {
                Rect box = section.box();
                Rect shown = new Rect(view.x() + box.x(), origin + box.y(), box.width(), box.height());
                if (shown.intersect(view).height() > 0) {
                    ShopArt.panel(g, shown, UiPalette.RAISED, 0);
                    drawHeader(g, section.group(), new Rect(shown.x(), shown.y(), shown.width(), section.header()));
                }
            }
        }
        // Also the rows out of view, because this is what updates which one is under the mouse.
        for (NoticeRow row : rows) {
            row.render(g, mouseX, mouseY, partialTick);
        }
        drawLines(g, origin + content.noteY(), UiPalette.MUTED);
        if (getFocused() instanceof NoticeRow focused) {
            SettingButton.outlineFocused(g, focused);
        }
    }

    private void drawHeader(GuiGraphics g, NoticeKind.Group group, Rect area) {
        // The first word is the name, and the rest stands small beside or below it.
        String[] name = text("group." + group.name().toLowerCase(Locale.ROOT)).getString().split(" ", 2);
        String rest = name.length > 1 ? name[1] : "";
        int left = area.x() + (area.height() >= LARGE_HEADER ? 11 : PADDING);
        boolean large = area.height() >= LARGE_HEADER && group != NoticeKind.Group.OTHER;
        switch (group) {
            case EVENTS -> {
                boolean tall = area.height() >= LARGE_PICTURE;
                night(g, area, tall ? ITEM : ITEM / 2);
                heading(g, name[0], rest, left, area.y() + (tall ? 11 : area.height() < LARGE_HEADER ? 4 : 8), tall ? 2 : 1.5F);
            }
            case LEVELS -> {
                int size = large ? 2 * ITEM : ITEM;
                int x = area.right() - size - (large ? 14 : PADDING);
                int y = area.y() + (large ? 8 : 5);
                ShopArt.glow(g, x + size / 2, y + size / 2, large ? 22 : 12, UiPalette.GREEN);
                ShopArt.item(g, SettingButton.font(), BOTTLE, x, y, size / (float) ITEM, 0, 0);
                if (large) {
                    heading(g, name[0], "", left, area.y() + 11, 2);
                    ShopArt.text(g, SettingButton.font(), rest, left, area.y() + 31, 1, UiPalette.MUTED);
                } else {
                    heading(g, name[0], rest, left, area.y() + 8, 1.5F);
                }
            }
            case SHOP -> {
                awning(g, area, large ? 12 : 5);
                heading(g, name[0], rest, left, area.y() + (large ? 19 : 11), large ? 2 : 1.5F);
            }
            case OTHER -> heading(g, name[0], rest, left, area.y() + (area.height() - 12) / 2 + 1, 1.5F);
        }
    }

    private static void heading(GuiGraphics g, String name, String rest, int x, int y, float scale) {
        Font font = SettingButton.font();
        ShopArt.text(g, font, name, x, y, scale, UiPalette.TEXT);
        if (!rest.isEmpty()) {
            ShopArt.text(g, font, rest, x + Math.round(font.width(name) * scale) + 5, y + Math.round((GLYPH - 1) * (scale - 1)), 1,
                    UiPalette.MUTED);
        }
    }

    private static void night(GuiGraphics g, Rect area, int block) {
        g.fillGradient(area.x(), area.y(), area.right(), area.bottom(), NIGHT, DUSK);
        int count = Math.ceilDiv(area.width(), block);
        for (int column = 0; column < count; column++) {
            int blocks = area.height() < LARGE_HEADER ? 1 : GROUND[column * GROUND.length / count];
            int x = area.x() + column * block;
            int shown = Math.min(block, area.right() - x);
            for (int i = 0; i < blocks; i++) {
                g.blit(i == 0 ? GRASS : DIRT, x, area.bottom() - (blocks - i) * block, shown, block, 0, 0,
                        shown * ITEM / block, ITEM, ITEM, ITEM);
            }
        }
        together(g, () -> {
            burst(g, area, 0.61F, 0.33F, 19, UiPalette.GOLD);
            burst(g, area, 0.83F, 0.46F, 14, PINK);
            burst(g, area, 0.41F, 0.53F, 11, UiPalette.CYAN);
        });
    }

    private static void burst(GuiGraphics g, Rect area, float across, float down, int size, int color) {
        int x = area.x() + Math.round(area.width() * across);
        int y = area.y() + Math.round(area.height() * down);
        float radius = size * Math.min(1, area.height() / 100F);
        for (int ray = 0; ray < RAYS; ray++) {
            double angle = 2 * Math.PI * ray / RAYS;
            dot(g, x, y, angle, radius * 0.45F, MenuPainter.alpha(color, 120));
            dot(g, x, y, angle, radius * 0.7F, MenuPainter.alpha(color, 190));
            dot(g, x, y, angle, radius, color);
        }
        g.fill(x, y, x + 2, y + 2, WHITE);
    }

    private static void dot(GuiGraphics g, int x, int y, double angle, float away, int color) {
        int left = x + (int) Math.round(Math.cos(angle) * away);
        int top = y + (int) Math.round(Math.sin(angle) * away);
        g.fill(left, top, left + 2, top + 2, color);
    }

    private static void awning(GuiGraphics g, Rect area, int height) {
        int stripes = Math.max(2, area.width() / STRIPE);
        together(g, () -> {
            for (int i = 0; i < stripes; i++) {
                int left = area.x() + area.width() * i / stripes;
                int right = area.x() + area.width() * (i + 1) / stripes;
                int color = i % 2 == 0 ? YELLOW_CLOTH : WHITE_CLOTH;
                g.fill(left, area.y(), right, area.y() + height, color);
                g.fill(left + 1, area.y() + height, right - 1, area.y() + height + 2, color);
            }
            g.fill(area.x(), area.y() + height - 2, area.right(), area.y() + height, CLOTH_SHADE);
        });
    }

    private static void shape(GuiGraphics g, Shape shape, int x, int y, int color) {
        int left = x - shape.width / 2;
        int top = y - shape.height / 2;
        together(g, () -> shape.dots.forEach(dot ->
                g.fill(left + dot.x(), top + dot.y(), left + dot.right(), top + dot.bottom(), color)));
    }

    // On its own every fill is a draw call; this makes it one for the whole picture.
    @SuppressWarnings("deprecation")
    private static void together(GuiGraphics g, Runnable fills) {
        g.drawManaged(fills);
    }

    private void drawLines(GuiGraphics g, int y, int color) {
        Font font = SettingButton.font();
        Rect view = layout.list().viewport();
        for (FormattedCharSequence line : text) {
            g.drawString(font, line, view.x() + (view.width() - font.width(line)) / 2, y, color, false);
            y += LINE_HEIGHT;
        }
    }

    private void drawFooter(GuiGraphics g) {
        Rect area = layout.footer();
        if (sync.silent() && !rows.isEmpty()) {
            SettingButton.drawText(g, text("no_answer"), area.x(), SettingButton.centered(area.y(), area.height()), area.width(), UiPalette.RED);
            return;
        }
        NoticeRow row = described();
        if (row != null) {
            row.drawDescription(g, area);
        }
    }

    /** The row under the mouse, else the one that the keyboard is on. */
    @Nullable
    private NoticeRow described() {
        for (NoticeRow row : rows) {
            if (row.isHovered()) {
                return row;
            }
        }
        return getFocused() instanceof NoticeRow row && minecraft.getLastInputType().isKeyboard() ? row : null;
    }

    private void drawScrollbar(GuiGraphics g, int mouseX, int mouseY) {
        if (!scrolls()) {
            return;
        }
        Rect track = layout.list().track();
        Rect thumb = layout.list().thumb(scroll, content.height());
        g.fill(track.x(), track.y(), track.right(), track.bottom(), UiPalette.BACKDROP);
        g.fill(thumb.x(), thumb.y(), thumb.right(), thumb.bottom(),
                draggingThumb || thumb.contains(mouseX, mouseY) ? UiPalette.CYAN : UiPalette.BORDER);
    }

    /** Draws ON or OFF beside a knob on the matching side, and returns the left edge. */
    private static int drawToggle(GuiGraphics g, int right, int middle, float scale, boolean on, boolean active) {
        Font font = SettingButton.font();
        Component label = CommonComponents.optionStatus(on);
        int labelWidth = Math.max(font.width(CommonComponents.OPTION_ON), font.width(CommonComponents.OPTION_OFF));
        int width = labelWidth + KNOB + 3 * KNOB_GAP;
        int left = right - Math.round(width * scale);
        int color = !active ? UiPalette.DISABLED : on ? UiPalette.GREEN : UiPalette.MUTED;
        g.pose().pushPose();
        g.pose().translate(left, middle - Math.round(SWITCH_HEIGHT * scale / 2), 0);
        g.pose().scale(scale, scale, 1);
        ShopArt.panel(g, new Rect(0, 0, width, SWITCH_HEIGHT), on && active ? ON_FILL : UiPalette.BACKDROP,
                on && active ? UiPalette.GREEN : UiPalette.BORDER);
        int knob = on ? width - KNOB_GAP - KNOB : KNOB_GAP;
        g.fill(knob, (SWITCH_HEIGHT - KNOB) / 2, knob + KNOB, (SWITCH_HEIGHT + KNOB) / 2, color);
        int labelX = on ? KNOB_GAP : 2 * KNOB_GAP + KNOB;
        g.drawString(font, label, labelX + (labelWidth - font.width(label)) / 2, (SWITCH_HEIGHT - GLYPH) / 2, color, false);
        g.pose().popPose();
        return left;
    }

    private boolean scrolls() {
        return !rows.isEmpty() && layout.list().maxScroll(content.height()) > 0;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (button == InputConstants.MOUSE_BUTTON_LEFT) {
            // The gear leads back to the settings, just like closing.
            if (online() && ModalShell.of(width, height).click(x, y, this::onClose, this::onClose)) {
                return true;
            }
            Rect track = layout.list().track();
            // Two pixels wider on both sides, because the bar itself is hard to hit.
            Rect grip = new Rect(track.x() - 2, track.y(), track.width() + 4, track.height());
            if (scrolls() && grip.contains(x, y)) {
                Rect thumb = layout.list().thumb(scroll, content.height());
                boolean onThumb = y >= thumb.y() && y < thumb.bottom();
                thumbGrab = onThumb ? y - thumb.y() : thumb.height() / 2.0;
                draggingThumb = true;
                scrollTo(layout.list().scrollForThumbTop(y - thumbGrab, content.height()));
                return true;
            }
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dragX, double dragY) {
        if (draggingThumb && button == InputConstants.MOUSE_BUTTON_LEFT) {
            scrollTo(layout.list().scrollForThumbTop(y - thumbGrab, content.height()));
            return true;
        }
        return super.mouseDragged(x, y, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (draggingThumb && button == InputConstants.MOUSE_BUTTON_LEFT) {
            draggingThumb = false;
            return true;
        }
        return super.mouseReleased(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        if (scrolls() && !draggingThumb && layout.frame().contains(x, y)) {
            scrollTo(scroll - scrollY * SCROLL_STEP);
            return true;
        }
        return super.mouseScrolled(x, y, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        GuiEventListener next = neighbour(keyCode);
        if (next != null) {
            setFocused(next);
            return true;
        }
        if (!scrolls()) {
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
        int step = Math.max(SCROLL_STEP, layout.list().viewport().height() - SCROLL_STEP);
        switch (keyCode) {
            case InputConstants.KEY_PAGEUP -> scrollTo(scroll - step);
            case InputConstants.KEY_PAGEDOWN -> scrollTo(scroll + step);
            case InputConstants.KEY_HOME -> scrollTo(0);
            case InputConstants.KEY_END -> scrollTo(content.height());
            default -> {
                return super.keyPressed(keyCode, scanCode, modifiers);
            }
        }
        return true;
    }

    // The game looks for the nearest widget on the screen, which skips rows that are scrolled out of view.
    @Nullable
    private GuiEventListener neighbour(int keyCode) {
        if (rows.isEmpty()) {
            return null;
        }
        GuiEventListener from = getFocused();
        if (from == quietRow) {
            return keyCode == InputConstants.KEY_DOWN ? columns.getFirst().getFirst() : null;
        }
        if (from == done) {
            return keyCode == InputConstants.KEY_UP ? columns.getFirst().getLast() : null;
        }
        if (!(from instanceof NoticeRow row)) {
            return null;
        }
        int column = 0;
        while (!columns.get(column).contains(row)) {
            column++;
        }
        List<NoticeRow> own = columns.get(column);
        int index = own.indexOf(row);
        return switch (keyCode) {
            case InputConstants.KEY_UP -> index > 0 ? own.get(index - 1) : quietRow;
            case InputConstants.KEY_DOWN -> index < own.size() - 1 ? own.get(index + 1) : done;
            case InputConstants.KEY_LEFT -> column > 0 ? beside(row, columns.get(column - 1)) : row;
            case InputConstants.KEY_RIGHT -> column < columns.size() - 1 ? beside(row, columns.get(column + 1)) : row;
            default -> null;
        };
    }

    private static NoticeRow beside(NoticeRow row, List<NoticeRow> column) {
        return column.stream().min(Comparator.comparingInt(other -> Math.abs(other.area.y() - row.area.y()))).orElse(row);
    }

    private static Component text(String key) {
        return Component.translatable(KEY + key);
    }

    /** The switch at the top. */
    private final class QuietRow extends SwitchRow {
        QuietRow() {
            super(layout.quiet(), text("quiet"), text("quiet.description").copy().append(" ").append(text("always")),
                    () -> sync.shown().quiet(), () -> sync.choose(null, !sync.shown().quiet()));
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            if (active && isHovered()) {
                ShopArt.panel(g, new Rect(getX(), getY(), getWidth(), getHeight()), UiPalette.HOVER, 0);
            }
            Font font = font();
            Size size = layout.size();
            boolean full = size == Size.FULL;
            int bell = full ? 3 * ITEM : size == Size.MEDIUM ? 2 * ITEM : getWidth() >= 300 ? ITEM : 0;
            int left = getX() + PADDING;
            if (bell > 0) {
                int top = getY() + (getHeight() - bell) / 2;
                if (active) {
                    ShopArt.glow(g, left + bell / 2, getY() + getHeight() / 2, Math.min(30, getHeight() / 2), UiPalette.GOLD);
                }
                ShopArt.item(g, font, BELL, left, top, bell / (float) ITEM, 0, 0);
                left += bell + (full ? 10 : 6);
            }
            int right = getRight() - (full ? 14 : PADDING);
            int room = drawToggle(g, right, getY() + getHeight() / 2, full ? 1.5F : 1, sync.shown().quiet(), active) - 4 - left;
            String name = getMessage().getString();
            float scale = size.split > 0 && font.width(name) * 1.5F <= room ? 1.5F : 1;
            int nameHeight = Math.round(GLYPH * scale);
            int gap = full ? 8 : 3;
            int top = getY() + (getHeight() - nameHeight - gap - GLYPH) / 2;
            ShopArt.text(g, font, cut(font, name, Math.round(room / scale)), left, top, scale, active ? UiPalette.TEXT : UiPalette.DISABLED);
            ShopArt.text(g, font, cut(font, text("quiet.description").getString(), room), left, top + nameHeight + gap, 1,
                    active ? UiPalette.MUTED : UiPalette.DISABLED);
        }
    }

    private static String cut(Font font, String value, int room) {
        if (font.width(value) <= room) {
            return value;
        }
        String dots = CommonComponents.ELLIPSIS.getString();
        return font.plainSubstrByWidth(value, Math.max(0, room - font.width(dots))) + dots;
    }

    /** A row of the list, which reacts to the mouse only where the list shows it. */
    private final class NoticeRow extends SwitchRow {
        private final NoticeKind kind;
        private final Section section;
        private final int index;
        // Measured from the top left of the list.
        private final Rect area;
        private final Component description;

        NoticeRow(Section section, int index) {
            this(section, index, section.kinds().get(index), text(section.kinds().get(index).id() + ".description"));
        }

        private NoticeRow(Section section, int index, NoticeKind kind, Component description) {
            super(new Rect(layout.list().viewport().x() + section.box().x(), 0, section.box().width(), section.rowHeight()),
                    text(kind.id()), description, () -> sync.shown().on(kind), () -> sync.choose(kind, !sync.shown().on(kind)));
            this.kind = kind;
            this.section = section;
            this.index = index;
            this.area = section.row(index);
            this.description = description;
            // The line below the list already explains the row.
            setTooltip(null);
        }

        /** With the picture of the group above its first row. */
        int top() {
            return index == 0 ? section.box().y() : area.y();
        }

        /** With the note below the last row, as far as both fit. */
        int bottom(int view) {
            boolean last = index == section.kinds().size() - 1 && columns.stream().anyMatch(column -> column.getLast() == this);
            return last && content.height() - area.y() <= view ? content.height() : area.bottom();
        }

        @Override
        protected boolean clicked(double x, double y) {
            return layout.list().viewport().contains(x, y) && super.clicked(x, y);
        }

        @Override
        public boolean isMouseOver(double x, double y) {
            return layout.list().viewport().contains(x, y) && super.isMouseOver(x, y);
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            Rect view = layout.list().viewport();
            if (getBottom() <= view.y() || getY() >= view.bottom()) {
                return;
            }
            boolean on = sync.shown().on(kind);
            boolean full = layout.size() == Size.FULL;
            int behind = isHovered() ? UiPalette.HOVER : UiPalette.RAISED;
            if (isHovered()) {
                g.fill(getX() + 1, getY(), getRight() - 1, getBottom(), behind);
            }
            if (index > 0) {
                g.fill(getX() + PADDING, getY(), getRight() - PADDING, getY() + 1, UiPalette.BORDER);
            }
            int middle = getY() + getHeight() / 2;
            int icon = getX() + (full ? 19 : 11);
            drawIcon(g, icon, middle);
            if (!on) {
                g.fill(icon - 9, middle - 9, icon + 9, middle + 9, OVER_ITEM_Z, MenuPainter.alpha(behind, OFF_SHADE));
            }
            Font font = font();
            int left = getX() + (full ? 35 : 22);
            int room = drawToggle(g, getRight() - (full ? PADDING : 5), middle, 1, on, true) - 2 - left;
            ShopArt.text(g, font, cut(font, getMessage().getString(), room), left, centered(getY(), getHeight()), 1,
                    on ? UiPalette.TEXT : UiPalette.MUTED);
        }

        private void drawIcon(GuiGraphics g, int x, int y) {
            Rect place = new Rect(x - 9, y - 9, 18, 18);
            switch (kind) {
                case EVENT_BAR -> bar(g, x, y, UiPalette.GOLD);
                case CHALLENGE_BAR -> bar(g, x, y, UiPalette.CYAN);
                case EVENT_CHAT -> shape(g, Shape.BUBBLE, x, y, UiPalette.CYAN);
                case LEVEL_POPUP -> shape(g, Shape.UP, x, y, UiPalette.GREEN);
                case UI_UPDATES -> shape(g, Shape.UP, x, y, UiPalette.CYAN);
                case EVENT_PROGRESS -> icon(g, Icon.STAR, x, y, UiPalette.GOLD);
                case LEVEL_GAINS -> icon(g, Icon.COIN, x, y, UiPalette.GOLD);
                case CHALLENGE_DONE -> icon(g, Icon.CHECK, x, y, UiPalette.GREEN);
                case DAILY_REWARD_REMINDER -> CounterArt.chest(g, place, false);
                case COINFLIP_INVITE -> FlipArt.coin(g, place, true);
                default -> ShopArt.item(g, font(), ITEMS.getOrDefault(kind, BELL), x - ITEM / 2, y - ITEM / 2, 1, 0, 0);
            }
        }

        private void drawDescription(GuiGraphics g, Rect area) {
            Font font = font();
            String name = getMessage().getString() + ":";
            int after = font.width(name) + 5;
            int y = centered(area.y(), area.height());
            if (after + font.width(description) <= area.width()) {
                ShopArt.text(g, font, name, area.x(), y, 1, UiPalette.TEXT);
                ShopArt.text(g, font, description.getString(), area.x() + after, y, 1, UiPalette.MUTED);
                return;
            }
            List<FormattedCharSequence> lines = font.split(description, area.width());
            int count = Math.min(2, lines.size());
            int top = area.y() + (area.height() - count * (GLYPH + 1)) / 2;
            for (int i = 0; i < count; i++) {
                g.drawString(font, lines.get(i), area.x(), top + i * (GLYPH + 1), UiPalette.MUTED, true);
            }
        }
    }

    private static void bar(GuiGraphics g, int x, int y, int color) {
        g.fill(x - 9, y - 3, x + 9, y + 3, UiPalette.BACKDROP);
        g.fill(x - 9, y - 3, x + 2, y + 3, color);
    }

    private static void icon(GuiGraphics g, Icon icon, int x, int y, int color) {
        ShopArt.icon(g, icon, x - icon.width() / 2, y - icon.height() / 2, 1, color);
    }

    private final class DoneButton extends AbstractButton {
        DoneButton() {
            super(layout.done().x(), layout.done().y(), layout.done().width(), layout.done().height(), CommonComponents.GUI_DONE);
        }

        @Override
        public void onPress() {
            onClose();
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            Font font = SettingButton.font();
            boolean lit = isHoveredOrFocused();
            ShopArt.panel(g, new Rect(getX(), getY(), getWidth(), getHeight()), lit ? UiPalette.HOVER : UiPalette.RAISED,
                    lit ? UiPalette.CYAN : 0);
            g.drawString(font, getMessage(), getX() + (getWidth() - font.width(getMessage())) / 2,
                    SettingButton.centered(getY(), getHeight()), lit ? UiPalette.CYAN : UiPalette.TEXT, false);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }
}
