package com.senne.betterui;

import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

/** Asks before the first download, and then shows how far the update is. It never opens by itself. */
final class UpdateScreen extends Screen {
    private static final int MAX_WIDTH = 260;
    private static final int HEIGHT = 112;
    private static final int MARGIN = 8;
    private static final int PADDING = 12;
    private static final int GAP = 6;
    private static final int TEXT_TOP = 30;
    private static final int TEXT_LINES = 3;
    private static final int BAR_HEIGHT = 4;

    @Nullable
    private final Screen parent;
    @Nullable
    private ModVersion offer;
    private Updates.Phase phase;
    private HubLayout.Rect box;

    UpdateScreen(@Nullable Screen parent) {
        super(Updates.text("title"));
        this.parent = parent;
        Updates.forgetFailure();
        offer = Updates.newest();
    }

    @Override
    protected void init() {
        phase = Updates.status().phase();
        int boxWidth = Math.min(MAX_WIDTH, width - 2 * MARGIN);
        box = new HubLayout.Rect((width - boxWidth) / 2, (height - HEIGHT) / 2, boxWidth, HEIGHT);
        switch (phase) {
            case NOT_STARTED -> {
                if (offer == null) {
                    buttons(null, null, "close", this::onClose);
                } else if (Updates.canInstall()) {
                    buttons("later", this::later, "update", Updates::start);
                } else {
                    buttons("later", this::later, "download", this::openPage);
                }
            }
            case WORKING -> buttons(null, null, "hide", this::onClose);
            case FAILED -> buttons("close", this::onClose, "download", this::openPage);
            case READY -> {
                if (minecraft.level == null) {
                    buttons("later", this::later, "quit", minecraft::stop);
                } else {
                    buttons(null, null, "close", this::onClose);
                }
            }
        }
    }

    private void buttons(@Nullable String second, @Nullable Runnable secondAction, String main, Runnable mainAction) {
        int buttonWidth = (box.width() - 2 * PADDING - GAP) / 2;
        int y = box.bottom() - PADDING - FlatButton.HEIGHT;
        if (second != null) {
            String label = Updates.text(second).getString();
            addRenderableWidget(new FlatButton(box.x() + PADDING, y, buttonWidth, label, label, secondAction));
        }
        String label = Updates.text(main).getString();
        int right = box.right() - PADDING - buttonWidth;
        addRenderableWidget(new FlatButton(right, y, buttonWidth, label, label, mainAction)).current = true;
    }

    private void later() {
        Updates.later();
        onClose();
    }

    private void openPage() {
        ConfirmLinkScreen.confirmLinkNow(parent, GitHubReleases.PAGE);
    }

    @Override
    public void tick() {
        if (phase != Updates.status().phase()) {
            rebuildWidgets();
        }
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private Component text() {
        if (phase != Updates.Phase.NOT_STARTED) {
            return Updates.status().text();
        }
        return offer == null ? Updates.text("none") : Updates.text(Updates.canInstall() ? "confirm" : "manual", offer.toString());
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (minecraft.level == null) {
            renderPanorama(g, partialTick);
        }
        Font font = UiFonts.select(this.font);
        g.fill(0, 0, width, height, ModalShell.DIM);
        g.fill(box.x(), box.y(), box.right(), box.bottom(), ModalShell.SURFACE);
        g.renderOutline(box.x(), box.y(), box.width(), box.height(), ModalShell.BORDER);
        int left = box.x() + PADDING;
        int innerWidth = box.width() - 2 * PADDING;
        g.drawString(font, title, left, box.y() + PADDING, UiPalette.TEXT, false);
        List<FormattedCharSequence> lines = font.split(text(), innerWidth);
        for (int line = 0; line < Math.min(TEXT_LINES, lines.size()); line++) {
            g.drawString(font, lines.get(line), left, box.y() + TEXT_TOP + line * (font.lineHeight + 1),
                    phase == Updates.Phase.FAILED ? UiPalette.RED : UiPalette.MUTED, false);
        }
        if (phase == Updates.Phase.WORKING) {
            int y = box.y() + TEXT_TOP + 2 * font.lineHeight;
            g.fill(left, y, left + innerWidth, y + BAR_HEIGHT, UiPalette.RAISED);
            g.fill(left, y, left + Math.round(innerWidth * Updates.status().progress()), y + BAR_HEIGHT, UiPalette.CYAN);
        }
    }
}
