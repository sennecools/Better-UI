package com.senne.betterui;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

/** The notices that the player can turn off on the current server; the server keeps every choice. */
final class NoticeScreen extends Screen {
    private static final String KEY = "notices.betterui.";
    private static final int PADDING = SettingButton.PADDING;
    private static final int ROW_HEIGHT = SettingButton.DESCRIBED_HEIGHT;
    private static final int LINE_HEIGHT = 10;
    private static final int SCROLL_STEP = 24;

    private final Screen parent;
    private final NoticeSync sync = new NoticeSync(new NoticeSync.Server() {
        @Override
        public boolean request() {
            return Network.request(Tab.OVERVIEW);
        }

        @Override
        public void send(String action, String arg) {
            Network.action(action, arg);
        }
    }, ClientUi.notices());
    private final List<NoticeRow> rows = new ArrayList<>();
    private Page page;
    private List<FormattedCharSequence> text;
    private Content content;
    private Layout layout;
    private SwitchRow quietRow;
    private double scroll;
    private boolean draggingThumb;
    private double thumbGrab;

    /** What the list shows: rows, or a message when there are none. */
    private record Page(Set<NoticeKind> kinds, String text) {
    }

    /** Where the headings, the rows and the note are, measured from the top of the list. */
    record Content(Map<NoticeKind.Group, Integer> headings, Map<NoticeKind, Integer> rows, int noteY, int height) {
        static final int HEADING_HEIGHT = 14;
        static final int GAP = 6;

        static Content of(Set<NoticeKind> kinds, int noteHeight) {
            Map<NoticeKind.Group, Integer> headings = new EnumMap<>(NoticeKind.Group.class);
            Map<NoticeKind, Integer> rows = new EnumMap<>(NoticeKind.class);
            int y = 0;
            for (NoticeKind kind : kinds) {
                if (!headings.containsKey(kind.group())) {
                    y += headings.isEmpty() ? 0 : GAP;
                    headings.put(kind.group(), y);
                    y += HEADING_HEIGHT;
                }
                rows.put(kind, y);
                y += ROW_HEIGHT;
            }
            return new Content(headings, rows, y + GAP, y + GAP + noteHeight);
        }

        /** The top of the row, or of the heading when the row is the first one below it. */
        int top(NoticeKind kind) {
            int heading = headings.get(kind.group());
            return rows.get(kind) == heading + HEADING_HEIGHT ? heading : rows.get(kind);
        }

        /** The bottom of the row, or of the note when the row is the last one. */
        int bottom(NoticeKind kind) {
            int bottom = rows.get(kind) + ROW_HEIGHT;
            return bottom + GAP == noteY ? height : bottom;
        }
    }

    record Layout(HubLayout.Rect panel, HubLayout.Rect quiet, HubLayout list, HubLayout.Rect done) {
        private static final int QUIET_HEIGHT = 28;
        private static final int TRACK_WIDTH = 4;
        private static final int LIST_TOP = BetterUiConfigScreen.Layout.HEADER_HEIGHT + PADDING + QUIET_HEIGHT + PADDING;
        private static final int LIST_BOTTOM = PADDING + FlatButton.HEIGHT + PADDING;

        static Layout of(int screenWidth, int screenHeight, int contentHeight) {
            int margins = 2 * BetterUiConfigScreen.Layout.MARGIN;
            int width = Math.min(BetterUiConfigScreen.Layout.MAX_WIDTH, screenWidth - margins);
            int height = Math.min(screenHeight - margins, LIST_TOP + contentHeight + LIST_BOTTOM);
            HubLayout.Rect panel = new HubLayout.Rect((screenWidth - width) / 2, (screenHeight - height) / 2, width, height);
            int left = panel.x() + PADDING;
            int inner = width - 2 * PADDING;
            HubLayout.Rect viewport = new HubLayout.Rect(left, panel.y() + LIST_TOP, inner, height - LIST_TOP - LIST_BOTTOM);
            HubLayout.Rect track = new HubLayout.Rect(
                    viewport.right() + (PADDING - TRACK_WIDTH) / 2, viewport.y(), TRACK_WIDTH, viewport.height());
            int doneWidth = Math.min(BetterUiConfigScreen.Layout.DONE_WIDTH, inner);
            return new Layout(panel,
                    new HubLayout.Rect(left, viewport.y() - PADDING - QUIET_HEIGHT, inner, QUIET_HEIGHT),
                    new HubLayout(panel, viewport, track, inner),
                    new HubLayout.Rect(panel.x() + (width - doneWidth) / 2, viewport.bottom() + PADDING, doneWidth, FlatButton.HEIGHT));
        }
    }

    NoticeScreen(Screen parent) {
        super(text("title"));
        this.parent = parent;
    }

    void update(NoticeState answer) {
        sync.update(answer);
        rebuildWhenChanged();
    }

    @Override
    public void tick() {
        sync.tick();
        rebuildWhenChanged();
    }

    // Only for another page, because the rows must keep the keyboard focus while switches change.
    private void rebuildWhenChanged() {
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
            return "offline";
        }
        if (sync.answered() || !sync.reachable()) {
            return "unsupported";
        }
        return sync.silent() ? "no_answer" : "loading";
    }

    @Override
    protected void init() {
        page = currentPage();
        int width = Layout.of(this.width, height, 0).quiet().width();
        text = SettingButton.font().split(text(page.text()), width - 2 * PADDING);
        boolean loading = page.text().equals("loading");
        // The room for every row while loading, so the page does not jump when the answer comes.
        content = Content.of(loading ? EnumSet.allOf(NoticeKind.class) : page.kinds(), text.size() * LINE_HEIGHT);
        layout = Layout.of(this.width, height, content.height());

        quietRow = addRenderableWidget(new SwitchRow(layout.quiet(), text("quiet"), text("quiet.description"),
                () -> sync.shown().quiet(), () -> sync.choose(null, !sync.shown().quiet())));
        quietRow.active = !page.kinds().isEmpty();
        rows.clear();
        for (NoticeKind kind : page.kinds()) {
            // Not a renderable, because the list draws its rows itself to clip them.
            rows.add(addWidget(new NoticeRow(kind)));
        }
        String done = CommonComponents.GUI_DONE.getString();
        HubLayout.Rect area = layout.done();
        addRenderableWidget(new FlatButton(area.x(), area.y(), area.width(), done, done, this::onClose));
        scrollTo(scroll);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public void removed() {
        sync.flush();
    }

    // A paused world does not answer.
    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private void scrollTo(double target) {
        scroll = layout.list().clampScroll(target, content.height());
        int origin = layout.list().originY(scroll);
        rows.forEach(row -> row.setY(origin + content.rows().get(row.kind)));
    }

    @Override
    public void setFocused(@Nullable GuiEventListener listener) {
        super.setFocused(listener);
        if (listener instanceof NoticeRow row && minecraft.getLastInputType().isKeyboard()) {
            double lowest = content.bottom(row.kind) - layout.list().viewport().height();
            scrollTo(Math.min(content.top(row.kind), Math.max(scroll, lowest)));
        }
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (minecraft.level == null) {
            renderPanorama(g, partialTick);
        }
        HubLayout.Rect panel = layout.panel();
        HubLayout.Rect quiet = layout.quiet();
        int titleRoom = quiet.width();
        g.fill(0, 0, width, height, ModalShell.DIM);
        BetterUiConfigScreen.drawPanel(g, panel);
        int titleY = SettingButton.centered(panel.y(), BetterUiConfigScreen.Layout.HEADER_HEIGHT);
        if (sync.silent() && !rows.isEmpty()) {
            Component problem = text("no_answer");
            int problemWidth = SettingButton.font().width(problem);
            titleRoom -= problemWidth + PADDING;
            SettingButton.drawText(g, problem, quiet.right() - problemWidth, titleY, problemWidth, UiPalette.RED);
        }
        SettingButton.drawText(g, title, quiet.x(), titleY, titleRoom, UiPalette.TEXT);
        g.fill(quiet.x(), quiet.y(), quiet.right(), quiet.bottom(), UiPalette.PANEL_TOP);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        HubLayout.Rect quiet = layout.quiet();
        g.renderOutline(quiet.x(), quiet.y(), quiet.width(), quiet.height(), ModalShell.BORDER);
        if (getFocused() == quietRow) {
            SettingButton.outlineFocused(g, quietRow);
        }
        HubLayout.Rect view = layout.list().viewport();
        g.enableScissor(view.x(), view.y(), view.right(), view.bottom());
        if (rows.isEmpty()) {
            int color = page.text().equals("no_answer") ? UiPalette.RED : UiPalette.MUTED;
            drawLines(g, view.y() + (view.height() - text.size() * LINE_HEIGHT) / 2, color);
        } else {
            drawRows(g, mouseX, mouseY, partialTick);
        }
        g.disableScissor();
        drawScrollbar(g, mouseX, mouseY);
    }

    private void drawRows(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        HubLayout.Rect view = layout.list().viewport();
        int origin = layout.list().originY(scroll);
        content.headings().forEach((group, y) -> SettingButton.drawText(g, text("group." + group.name().toLowerCase(Locale.ROOT)),
                view.x(), SettingButton.centered(origin + y, Content.HEADING_HEIGHT), view.width(), UiPalette.CYAN));
        for (NoticeRow row : rows) {
            row.render(g, mouseX, mouseY, partialTick);
        }
        drawLines(g, origin + content.noteY(), UiPalette.MUTED);
        if (getFocused() instanceof NoticeRow focused) {
            SettingButton.outlineFocused(g, focused);
        }
    }

    private void drawLines(GuiGraphics g, int y, int color) {
        Font font = SettingButton.font();
        HubLayout.Rect view = layout.list().viewport();
        for (FormattedCharSequence line : text) {
            g.drawString(font, line, view.x() + (view.width() - font.width(line)) / 2, y, color, false);
            y += LINE_HEIGHT;
        }
    }

    private void drawScrollbar(GuiGraphics g, int mouseX, int mouseY) {
        if (!scrolls()) {
            return;
        }
        HubLayout.Rect track = layout.list().track();
        HubLayout.Rect thumb = layout.list().thumb(scroll, content.height());
        g.fill(track.x(), track.y(), track.right(), track.bottom(), UiPalette.BACKDROP);
        g.fill(thumb.x(), thumb.y(), thumb.right(), thumb.bottom(),
                draggingThumb || thumb.contains(mouseX, mouseY) ? UiPalette.CYAN : UiPalette.BORDER);
    }

    private boolean scrolls() {
        return !rows.isEmpty() && layout.list().maxScroll(content.height()) > 0;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        HubLayout.Rect track = layout.list().track();
        // Two pixels wider on both sides, because the bar itself is hard to hit.
        HubLayout.Rect grip = new HubLayout.Rect(track.x() - 2, track.y(), track.width() + 4, track.height());
        if (button == InputConstants.MOUSE_BUTTON_LEFT && scrolls() && grip.contains(x, y)) {
            HubLayout.Rect thumb = layout.list().thumb(scroll, content.height());
            boolean onThumb = y >= thumb.y() && y < thumb.bottom();
            thumbGrab = onThumb ? y - thumb.y() : thumb.height() / 2.0;
            draggingThumb = true;
            scrollTo(layout.list().scrollForThumbTop(y - thumbGrab, content.height()));
            return true;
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
        if (scrolls() && !draggingThumb && layout.panel().contains(x, y)) {
            scrollTo(scroll - scrollY * SCROLL_STEP);
            return true;
        }
        return super.mouseScrolled(x, y, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!scrolls()) {
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
        // Row by row, because a heading between two rows can be higher than the way to the button below the list.
        if (getFocused() instanceof NoticeRow row && (keyCode == InputConstants.KEY_UP || keyCode == InputConstants.KEY_DOWN)) {
            int next = rows.indexOf(row) + (keyCode == InputConstants.KEY_DOWN ? 1 : -1);
            if (next >= 0 && next < rows.size()) {
                setFocused(rows.get(next));
                return true;
            }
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

    private static Component text(String key) {
        return Component.translatable(KEY + key);
    }

    /** A row of the list, which reacts to the mouse only where the list shows it. */
    private final class NoticeRow extends SwitchRow {
        private final NoticeKind kind;

        NoticeRow(NoticeKind kind) {
            super(new HubLayout.Rect(layout.quiet().x(), 0, layout.quiet().width(), ROW_HEIGHT),
                    text(kind.id()), text(kind.id() + ".description"),
                    () -> sync.shown().on(kind), () -> sync.choose(kind, !sync.shown().on(kind)));
            this.kind = kind;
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
            g.fill(getX(), getY(), getRight(), getBottom(), UiPalette.PANEL_TOP);
            super.renderWidget(g, mouseX, mouseY, partialTick);
        }
    }
}
