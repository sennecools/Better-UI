package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

/** Asked before joining a server when a newer version is known, because a message after joining is easy to miss. */
public final class UpdateJoinScreen extends Screen {
    private static final int MAX_WIDTH = 376;
    private static final int MAX_HEIGHT = 200;
    private static final int PICTURE = 48;
    private static final int BAR = 6;

    @Nullable
    private final Screen parent;
    private final Runnable join;
    private final ItemStack picture = new ItemStack(Items.FIREWORK_ROCKET);
    @Nullable
    private final ModVersion offer = Updates.newest();
    private Updates.Phase phase = Updates.Phase.NOT_STARTED;

    record Layout(Rect box, Rect picture, Rect title, Rect text, PageFrame.Answers answers) {
        static Layout of(int screenWidth, int screenHeight) {
            int width = Math.min(MAX_WIDTH, screenWidth - 2 * ModalShell.MARGIN);
            int height = Math.min(MAX_HEIGHT, screenHeight - 2 * ModalShell.MARGIN);
            Rect box = new Rect((screenWidth - width) / 2, (screenHeight - height) / 2, width, height);
            Rect area = new Rect(box.x() + Ui.WIDE, box.y() + Ui.WIDE, width - 2 * Ui.WIDE, height - 2 * Ui.WIDE);
            Rect picture = new Rect(area.x() + (area.width() - PICTURE) / 2, area.y(), PICTURE, PICTURE);
            Rect title = new Rect(area.x(), picture.bottom() + Ui.NORMAL, area.width(), Ui.Type.HERO.height());
            Rect buttons = new Rect(area.x(), area.bottom() - Ui.Button.LARGE.height, area.width(), Ui.Button.LARGE.height);
            Rect text = new Rect(area.x(), title.bottom() + Ui.NORMAL, area.width(), buttons.y() - Ui.NORMAL - title.bottom() - Ui.NORMAL);
            return new Layout(box, picture, title, text, PageFrame.split(buttons));
        }
    }

    private UpdateJoinScreen(@Nullable Screen parent, Runnable join) {
        super(Updates.text("join.title"));
        this.parent = parent;
        this.join = join;
        Updates.forgetFailure();
    }

    /** Joins right away, or after the player chose that. A server that sends the player on to another one never waits. */
    public static void ask(Screen parent, boolean transfer, Runnable join) {
        if (!Updates.asksBeforeJoin() || transfer) {
            join.run();
            return;
        }
        Updates.askedBeforeJoin();
        Minecraft.getInstance().setScreen(new UpdateJoinScreen(parent, join));
    }

    @Override
    protected void init() {
        phase = Updates.status().phase();
        PageFrame.Answers answers = Layout.of(width, height).answers();
        switch (phase) {
            case NOT_STARTED -> addRenderableWidget(new Answer(answers.yes(), List.of("Update and close", "Update"), true, Updates::start));
            case FAILED -> addRenderableWidget(new Answer(answers.yes(), List.of("Download"), true,
                    () -> ConfirmLinkScreen.confirmLinkNow(this, GitHubReleases.PAGE)));
            case WORKING, READY -> { }
        }
        addRenderableWidget(new Answer(answers.no(), List.of("Join anyway", "Join"), false, () -> {
            Updates.joinAnyway();
            join.run();
        }));
    }

    @Override
    public void tick() {
        Updates.Phase now = Updates.status().phase();
        if (now == Updates.Phase.READY) {
            minecraft.stop();
        } else if (now != phase) {
            rebuildWidgets();
        }
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    private List<String> lines() {
        return switch (phase) {
            case NOT_STARTED -> List.of("Better-UI " + offer + " is out.", "The game downloads it and closes.",
                    "Start it again and you have the new version.");
            case WORKING, READY -> List.of(Updates.status().text().getString(), "The game closes when it is done.");
            case FAILED -> List.of(Updates.status().text().getString());
        };
    }

    @Override
    public Component getNarrationMessage() {
        return CommonComponents.joinForNarration(title, Component.literal(String.join(" ", lines())));
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (minecraft.level == null) {
            renderPanorama(g, partialTick);
        }
        Font font = UiFonts.select(this.font);
        Layout layout = Layout.of(width, height);
        Rect box = layout.box();
        g.fill(0, 0, width, height, ModalShell.DIM);
        g.fillGradient(box.x(), box.y(), box.right(), box.bottom(), UiPalette.PANEL_TOP, UiPalette.PANEL_BOTTOM);
        ShopArt.outline(g, box, UiPalette.BORDER);
        Rect rocket = layout.picture();
        ShopArt.glow(g, rocket.x() + PICTURE / 2, rocket.y() + PICTURE / 2, PICTURE / 2 + Ui.SMALL, UiPalette.GOLD);
        ShopArt.item(g, font, picture, rocket.x(), rocket.y(), PICTURE / 16F, 0, 0);
        Ui.text(g, font, title.getString(), layout.title(), Ui.Type.HERO, Ui.Align.CENTER, UiPalette.TEXT);

        Rect text = layout.text();
        int y = text.y();
        for (String line : lines()) {
            for (String part : Ui.wrap(font, line, text.width(), 3)) {
                Ui.text(g, font, part, new Rect(text.x(), y, text.width(), Ui.LINE), Ui.Type.BODY, Ui.Align.CENTER,
                        phase == Updates.Phase.FAILED ? UiPalette.RED : UiPalette.TEXT);
                y += Ui.LINE;
            }
        }
        if (phase == Updates.Phase.WORKING) {
            Rect bar = new Rect(layout.answers().yes().x(), layout.answers().yes().y() + (layout.answers().yes().height() - BAR) / 2,
                    layout.answers().yes().width(), BAR);
            g.fill(bar.x(), bar.y(), bar.right(), bar.bottom(), UiPalette.BACKDROP);
            g.fill(bar.x(), bar.y(), bar.x() + Math.round(bar.width() * Updates.status().progress()), bar.bottom(), UiPalette.CYAN);
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        SettingButton.outlineFocused(g, getFocused());
    }

    private static final class Answer extends SettingButton {
        private final List<String> labels;
        private final boolean main;
        private final Runnable action;

        Answer(Rect area, List<String> labels, boolean main, Runnable action) {
            super(area, Component.literal(labels.getFirst()), CommonComponents.EMPTY);
            this.labels = labels;
            this.main = main;
            this.action = action;
        }

        @Override
        public void onPress() {
            action.run();
        }

        @Override
        Component narratedState() {
            return getMessage();
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            Ui.button(g, font(), new Rect(getX(), getY(), getWidth(), getHeight()), null, labels,
                    main ? ShopArt.Look.PRIMARY : ShopArt.Look.QUIET, isHovered());
        }
    }
}
