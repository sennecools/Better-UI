package com.senne.betterui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

/** The Better-UI settings, opened from the mod list or the hub; every change applies and saves at once. */
final class BetterUiConfigScreen extends Screen {
    private static final String KEY = "options.betterui.";
    private static final int CARD = UiPalette.PANEL_TOP;
    private static final int RAISED = UiPalette.RAISED;
    private static final int BORDER = ModalShell.BORDER;
    private static final int CYAN = UiPalette.CYAN;
    private static final int EMERALD = UiPalette.GREEN;
    private static final int TEXT = UiPalette.TEXT;
    private static final int MUTED = UiPalette.MUTED;
    private static final int DISABLED = UiPalette.DISABLED;
    private static final int GLYPH_HEIGHT = 8;
    private static final int PADDING = 8;
    private static final int LINE_GAP = 2;
    private static final int KNOB = 6;
    private static final int KNOB_GAP = 3;
    private static final int SWITCH_HEIGHT = 12;

    @Nullable
    private final Screen parent;
    private final State state;
    private final List<FeatureRow> rows = new ArrayList<>();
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

    record Layout(HubLayout.Rect panel, HubLayout.Rect styles, HubLayout.Rect features, HubLayout.Rect done) {
        static final int HEADER_HEIGHT = 24;
        static final int DESCRIBED_ROW_HEIGHT = 24;
        private static final int MAX_WIDTH = 340;
        private static final int MARGIN = 8;
        private static final int STYLES_HEIGHT = 20;
        private static final int STYLE_NOTE_HEIGHT = 20;
        private static final int MIN_ROW_HEIGHT = 12;
        private static final int MAX_ROW_HEIGHT = 28;
        private static final int DONE_WIDTH = 100;
        private static final int ROWS = ChatConfig.Feature.values().length;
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
            HubLayout.Rect features = new HubLayout.Rect(left, styles.bottom() + STYLE_NOTE_HEIGHT, inner, ROWS * rowHeight);
            int doneWidth = Math.min(DONE_WIDTH, inner);
            HubLayout.Rect done = new HubLayout.Rect(
                    panel.x() + (width - doneWidth) / 2, features.bottom() + PADDING, doneWidth, FlatButton.HEIGHT);
            return new Layout(panel, styles, features, done);
        }

        HubLayout.Rect style(UiStyle style) {
            int count = UiStyle.values().length;
            int from = styles.width() * style.ordinal() / count;
            int to = styles.width() * (style.ordinal() + 1) / count;
            return new HubLayout.Rect(styles.x() + from, styles.y(), to - from, styles.height());
        }

        HubLayout.Rect feature(ChatConfig.Feature feature) {
            int height = features.height() / ROWS;
            return new HubLayout.Rect(features.x(), features.y() + feature.ordinal() * height, features.width(), height);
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
        rows.forEach(row -> row.active = row.feature.worksIn(ChatConfig.uiStyle()));
    }

    @Override
    protected void init() {
        layout = Layout.of(width, height);
        for (UiStyle style : UiStyle.values()) {
            addRenderableWidget(new StyleButton(style));
        }
        rows.clear();
        for (ChatConfig.Feature feature : ChatConfig.Feature.values()) {
            rows.add(addRenderableWidget(new FeatureRow(feature)));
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
        int headerBottom = panel.y() + Layout.HEADER_HEIGHT;
        g.fill(panel.x(), panel.y(), panel.right(), panel.bottom(), ModalShell.SURFACE);
        g.fill(panel.x(), panel.y(), panel.right(), headerBottom, CARD);
        g.fill(panel.x(), headerBottom - 1, panel.right(), headerBottom, BORDER);
        g.renderOutline(panel.x(), panel.y(), panel.width(), panel.height(), BORDER);

        HubLayout.Rect styles = layout.styles();
        HubLayout.Rect features = layout.features();
        g.fill(features.x(), features.y(), features.right(), features.bottom(), CARD);
        drawText(g, title, styles.x(), centered(panel.y(), Layout.HEADER_HEIGHT), styles.width(), TEXT);
        drawText(g, description(state.values().uiStyle()), styles.x(),
                centered(styles.bottom(), Layout.STYLE_NOTE_HEIGHT), styles.width(), MUTED);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        outline(g, layout.styles(), BORDER);
        outline(g, layout.features(), BORDER);
        // Drawn last, so neither the frames nor a neighbour cover it.
        if (getFocused() instanceof SettingButton focused && minecraft.getLastInputType().isKeyboard()) {
            outline(g, focused.area, TEXT);
        }
    }

    private static void outline(GuiGraphics g, HubLayout.Rect area, int color) {
        g.renderOutline(area.x(), area.y(), area.width(), area.height(), color);
    }

    private static int centered(int top, int height) {
        return top + (height - GLYPH_HEIGHT) / 2;
    }

    // Selected again for every use, because changing the style here also changes the font.
    private Font uiFont() {
        return UiFonts.select(font);
    }

    private void drawText(GuiGraphics g, Component text, int x, int y, int maxWidth, int color) {
        g.drawString(uiFont(), fit(text, maxWidth), x, y, color, false);
    }

    private FormattedCharSequence fit(Component text, int maxWidth) {
        Font font = uiFont();
        if (font.width(text) <= maxWidth) {
            return text.getVisualOrderText();
        }
        FormattedText start = font.substrByWidth(text, Math.max(0, maxWidth - font.width(CommonComponents.ELLIPSIS)));
        return Language.getInstance().getVisualOrder(FormattedText.composite(start, CommonComponents.ELLIPSIS));
    }

    private static Component label(Enum<?> setting) {
        return Component.translatable(KEY + setting.name().toLowerCase(Locale.ROOT));
    }

    private static Component description(Enum<?> setting) {
        return Component.translatable(KEY + setting.name().toLowerCase(Locale.ROOT) + ".description");
    }

    private abstract static class SettingButton extends AbstractButton {
        final HubLayout.Rect area;
        final Component description;

        SettingButton(HubLayout.Rect area, Enum<?> setting) {
            super(area.x(), area.y(), area.width(), area.height(), label(setting));
            this.area = area;
            this.description = description(setting);
        }

        abstract Component narratedState();

        @Override
        protected MutableComponent createNarrationMessage() {
            return wrapDefaultNarrationMessage(narratedState());
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
            output.add(NarratedElementType.HINT, description);
        }
    }

    private final class StyleButton extends SettingButton {
        private final UiStyle style;

        StyleButton(UiStyle style) {
            super(layout.style(style), style);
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
            g.drawString(uiFont(), label, getX() + (getWidth() - uiFont().width(label)) / 2,
                    centered(getY(), getHeight()), color, false);
        }
    }

    private final class FeatureRow extends SettingButton {
        private final ChatConfig.Feature feature;
        private final boolean described;

        FeatureRow(ChatConfig.Feature feature) {
            super(layout.feature(feature), feature);
            this.feature = feature;
            this.described = getHeight() >= Layout.DESCRIBED_ROW_HEIGHT;
            if (!described) {
                // The description is already narrated as the hint of every row.
                setTooltip(Tooltip.create(description, null));
            }
        }

        private boolean on() {
            return feature.worksIn(ChatConfig.uiStyle()) && state.values().enabled(feature);
        }

        @Override
        public void onPress() {
            state.toggle(feature);
        }

        @Override
        Component narratedState() {
            return CommonComponents.optionStatus(getMessage(), on());
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            if (active && isHovered()) {
                g.fill(getX(), getY(), getRight(), getBottom(), RAISED);
            }
            if (feature.ordinal() > 0) {
                g.fill(getX(), getY(), getRight(), getY() + 1, BORDER);
            }
            int left = getX() + PADDING;
            int textWidth = drawSwitch(g) - PADDING - left;
            int color = active ? TEXT : DISABLED;
            if (described) {
                int top = getY() + (getHeight() - 2 * GLYPH_HEIGHT - LINE_GAP) / 2;
                drawText(g, getMessage(), left, top, textWidth, color);
                drawText(g, description, left, top + GLYPH_HEIGHT + LINE_GAP, textWidth, active ? MUTED : DISABLED);
            } else {
                drawText(g, getMessage(), left, centered(getY(), getHeight()), textWidth, color);
            }
        }

        /** Draws ON or OFF beside a knob on the matching side, and returns the left edge. */
        private int drawSwitch(GuiGraphics g) {
            Font font = uiFont();
            boolean on = on();
            Component label = CommonComponents.optionStatus(on);
            int labelWidth = Math.max(font.width(CommonComponents.OPTION_ON), font.width(CommonComponents.OPTION_OFF));
            int width = labelWidth + KNOB + 3 * KNOB_GAP;
            int x = getRight() - PADDING - width;
            int y = getY() + (getHeight() - SWITCH_HEIGHT) / 2;
            int color = !active ? DISABLED : on ? EMERALD : MUTED;
            g.fill(x, y, x + width, y + SWITCH_HEIGHT, RAISED);
            g.renderOutline(x, y, width, SWITCH_HEIGHT, active && on ? EMERALD : BORDER);
            int knobX = on ? x + width - KNOB_GAP - KNOB : x + KNOB_GAP;
            g.fill(knobX, y + KNOB_GAP, knobX + KNOB, y + SWITCH_HEIGHT - KNOB_GAP, color);
            int labelX = on ? x + KNOB_GAP : x + 2 * KNOB_GAP + KNOB;
            g.drawString(font, label, labelX + (labelWidth - font.width(label)) / 2, y + 2, color, false);
            return x;
        }
    }
}
