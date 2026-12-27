package com.senne.betterui;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

/** The Better-UI settings, opened from the mod list or the hub; every change applies and saves at once. */
final class BetterUiConfigScreen extends Screen {
    private static final String KEY = "options.betterui.";
    private static final int CARD = UiPalette.PANEL_TOP;
    private static final int RAISED = UiPalette.RAISED;
    private static final int BORDER = ModalShell.BORDER;
    private static final int CYAN = UiPalette.CYAN;
    private static final int TEXT = UiPalette.TEXT;
    private static final int MUTED = UiPalette.MUTED;
    private static final int PADDING = SettingButton.PADDING;

    @Nullable
    private final Screen parent;
    private final State state;
    private final Map<ChatConfig.Feature, SwitchRow> switches = new EnumMap<>(ChatConfig.Feature.class);
    private Layout layout;

    /** The saved preferences being edited, which the vanilla style ignores but never changes. */
    static final class State {
        private final Consumer<ChatConfig.Values> save;
        private ChatConfig.Values values;

        State(Consumer<ChatConfig.Values> save, ChatConfig.Values initial) {
            this.save = save;
            this.values = initial;
        }

        ChatConfig.Values values() {
            return values;
        }

        void select(UiStyle style) {
            if (values.uiStyle() != style) {
                change(values.withStyle(style));
            }
        }

        void toggle(ChatConfig.Feature feature) {
            change(values.toggled(feature));
        }

        private void change(ChatConfig.Values next) {
            values = next;
            save.accept(next);
        }
    }

    record Layout(HubLayout.Rect panel, HubLayout.Rect styles, HubLayout.Rect rows, HubLayout.Rect done) {
        static final int HEADER_HEIGHT = 24;
        static final int MAX_WIDTH = 340;
        static final int MARGIN = 8;
        static final int DONE_WIDTH = 100;
        private static final int STYLES_HEIGHT = 20;
        private static final int STYLE_NOTE_HEIGHT = 20;
        private static final int MIN_ROW_HEIGHT = 12;
        private static final int MAX_ROW_HEIGHT = 28;
        // The link to the notifications comes first, and then every feature.
        private static final int ROWS = 1 + ChatConfig.Feature.values().length;
        private static final int FIXED_HEIGHT =
                HEADER_HEIGHT + PADDING + STYLES_HEIGHT + STYLE_NOTE_HEIGHT + PADDING + FlatButton.HEIGHT + PADDING;

        static Layout of(int screenWidth, int screenHeight) {
            int width = Math.min(MAX_WIDTH, screenWidth - 2 * MARGIN);
            int rowHeight = Math.clamp((screenHeight - 2 * MARGIN - FIXED_HEIGHT) / ROWS, MIN_ROW_HEIGHT, MAX_ROW_HEIGHT);
            int height = FIXED_HEIGHT + ROWS * rowHeight;
            HubLayout.Rect panel = new HubLayout.Rect(
                    (screenWidth - width) / 2, Math.max(0, (screenHeight - height) / 2), width, height);
            int left = panel.x() + PADDING;
            int inner = width - 2 * PADDING;
            HubLayout.Rect styles = new HubLayout.Rect(left, panel.y() + HEADER_HEIGHT + PADDING, inner, STYLES_HEIGHT);
            HubLayout.Rect rows = new HubLayout.Rect(left, styles.bottom() + STYLE_NOTE_HEIGHT, inner, ROWS * rowHeight);
            int doneWidth = Math.min(DONE_WIDTH, inner);
            HubLayout.Rect done = new HubLayout.Rect(
                    panel.x() + (width - doneWidth) / 2, rows.bottom() + PADDING, doneWidth, FlatButton.HEIGHT);
            return new Layout(panel, styles, rows, done);
        }

        HubLayout.Rect style(UiStyle style) {
            int count = UiStyle.values().length;
            int from = styles.width() * style.ordinal() / count;
            int to = styles.width() * (style.ordinal() + 1) / count;
            return new HubLayout.Rect(styles.x() + from, styles.y(), to - from, styles.height());
        }

        HubLayout.Rect notices() {
            return row(0);
        }

        HubLayout.Rect feature(ChatConfig.Feature feature) {
            return row(1 + feature.ordinal());
        }

        private HubLayout.Rect row(int index) {
            int height = rows.height() / ROWS;
            return new HubLayout.Rect(rows.x(), rows.y() + index * height, rows.width(), height);
        }
    }

    BetterUiConfigScreen(@Nullable Screen parent) {
        super(Component.translatable(KEY + "title"));
        this.parent = parent;
        this.state = new State(this::apply, ChatConfig.current());
    }

    private void apply(ChatConfig.Values values) {
        ChatConfig.set(values);
        InlineImages.layOutAgain();
        updateRows();
    }

    private void updateRows() {
        switches.forEach((feature, row) -> row.active = feature.worksIn(ChatConfig.uiStyle()));
    }

    @Override
    protected void init() {
        layout = Layout.of(width, height);
        for (UiStyle style : UiStyle.values()) {
            addRenderableWidget(new StyleButton(style));
        }
        addRenderableWidget(new NoticesRow());
        for (ChatConfig.Feature feature : ChatConfig.Feature.values()) {
            switches.put(feature, addRenderableWidget(new SwitchRow(layout.feature(feature), label(feature), description(feature),
                    () -> feature.worksIn(ChatConfig.uiStyle()) && state.values().enabled(feature), () -> state.toggle(feature))));
        }
        updateRows();
        String done = CommonComponents.GUI_DONE.getString();
        HubLayout.Rect area = layout.done();
        addRenderableWidget(new FlatButton(area.x(), area.y(), area.width(), done, done, this::onClose));
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return parent == null || parent.isPauseScreen();
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (minecraft.level == null) {
            renderPanorama(g, partialTick);
        }
        g.fill(0, 0, width, height, ModalShell.DIM);
        HubLayout.Rect panel = layout.panel();
        drawPanel(g, panel);
        HubLayout.Rect styles = layout.styles();
        HubLayout.Rect rows = layout.rows();
        g.fill(rows.x(), rows.y(), rows.right(), rows.bottom(), CARD);
        SettingButton.drawText(g, title, styles.x(),
                SettingButton.centered(panel.y(), Layout.HEADER_HEIGHT), styles.width(), TEXT);
        SettingButton.drawText(g, description(state.values().uiStyle()), styles.x(),
                SettingButton.centered(styles.bottom(), Layout.STYLE_NOTE_HEIGHT), styles.width(), MUTED);
    }

    static void drawPanel(GuiGraphics g, HubLayout.Rect panel) {
        int headerBottom = panel.y() + Layout.HEADER_HEIGHT;
        g.fill(panel.x(), panel.y(), panel.right(), panel.bottom(), ModalShell.SURFACE);
        g.fill(panel.x(), panel.y(), panel.right(), headerBottom, CARD);
        g.fill(panel.x(), headerBottom - 1, panel.right(), headerBottom, BORDER);
        g.renderOutline(panel.x(), panel.y(), panel.width(), panel.height(), BORDER);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        outline(g, layout.styles());
        outline(g, layout.rows());
        SettingButton.outlineFocused(g, getFocused());
    }

    private static void outline(GuiGraphics g, HubLayout.Rect area) {
        g.renderOutline(area.x(), area.y(), area.width(), area.height(), BORDER);
    }

    private static Component label(Enum<?> setting) {
        return Component.translatable(KEY + setting.name().toLowerCase(Locale.ROOT));
    }

    private static Component description(Enum<?> setting) {
        return Component.translatable(KEY + setting.name().toLowerCase(Locale.ROOT) + ".description");
    }

    private final class StyleButton extends SettingButton {
        private final UiStyle style;

        StyleButton(UiStyle style) {
            super(layout.style(style), label(style), description(style));
            this.style = style;
        }

        private boolean selected() {
            return state.values().uiStyle() == style;
        }

        @Override
        public void onPress() {
            state.select(style);
        }

        @Override
        Component narratedState() {
            return selected() ? Component.translatable("narrator.select", getMessage()) : getMessage();
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            boolean selected = selected();
            g.fill(getX(), getY(), getRight(), getBottom(), selected || isHovered() ? RAISED : CARD);
            if (style.ordinal() > 0) {
                g.fill(getX(), getY(), getX() + 1, getBottom(), BORDER);
            }
            if (selected) {
                g.fill(getX() + 1, getBottom() - 3, getRight() - 1, getBottom() - 1, CYAN);
            }
            FormattedCharSequence label = fit(getMessage(), getWidth() - PADDING);
            int color = selected ? CYAN : isHovered() ? TEXT : MUTED;
            Font font = font();
            g.drawString(font, label, getX() + (getWidth() - font.width(label)) / 2,
                    centered(getY(), getHeight()), color, false);
        }
    }

    /** The first row, so it needs no line above it. */
    private final class NoticesRow extends SettingButton {
        private static final String ARROW = ">";

        NoticesRow() {
            super(layout.notices(), Component.translatable(KEY + "notices"), Component.translatable(KEY + "notices.description"));
            explainWhenLow();
        }

        @Override
        public void onPress() {
            minecraft.setScreen(new NoticeScreen(BetterUiConfigScreen.this));
        }

        @Override
        Component narratedState() {
            return getMessage();
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            if (isHovered()) {
                g.fill(getX(), getY(), getRight(), getBottom(), RAISED);
            }
            Font font = font();
            int arrowX = getRight() - PADDING - font.width(ARROW);
            g.drawString(font, ARROW, arrowX, centered(getY(), getHeight()), isHovered() ? TEXT : MUTED, false);
            drawLabels(g, arrowX);
        }
    }
}
