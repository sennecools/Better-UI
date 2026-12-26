package com.senne.betterui;

import java.util.List;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;

/** The bar on the title screen that offers a new version, or asks for a restart once it is installed. */
@EventBusSubscriber(modid = "betterui", value = Dist.CLIENT)
final class UpdateNotice extends AbstractWidget {
    private static final int TOP = 4;
    private static final int PADDING = 4;
    private static final int GAP = 4;
    private static final int TEXT_GAP = 6;
    private static final int BUTTON_PADDING = 8;
    private static final int ROW = FlatButton.HEIGHT + 2 * PADDING;

    private final int screenWidth;
    private final FlatButton update;
    private final FlatButton download;
    private final FlatButton quit;
    private final FlatButton later;

    private UpdateNotice(Screen screen) {
        super(0, TOP, 0, ROW, Component.empty());
        Minecraft minecraft = Minecraft.getInstance();
        active = false;
        screenWidth = screen.width;
        update = button("update", () -> {
            Updates.start();
            minecraft.setScreen(new UpdateScreen(screen));
        });
        download = button("download", () -> ConfirmLinkScreen.confirmLinkNow(screen, GitHubReleases.PAGE));
        quit = button("quit", minecraft::stop);
        later = button("later", Updates::later);
        update.current = true;
        download.current = true;
        quit.current = true;
    }

    @SubscribeEvent
    static void onScreenInit(ScreenEvent.Init.Post event) {
        if (event.getScreen() instanceof TitleScreen title) {
            UpdateNotice notice = new UpdateNotice(title);
            event.addListener(notice);
            notice.buttons().forEach(event::addListener);
            notice.refresh();
        }
    }

    private static FlatButton button(String key, Runnable action) {
        String label = Updates.text(key).getString();
        int width = UiFonts.select(Minecraft.getInstance().font).width(label) + 2 * BUTTON_PADDING;
        return new FlatButton(0, 0, width, label, label, action);
    }

    private Stream<FlatButton> buttons() {
        return Stream.of(update, download, quit, later);
    }

    // Runs every frame before the buttons are drawn, because the check can finish while the title screen is open.
    private boolean refresh() {
        boolean shown = Updates.showsOnTitle();
        boolean ready = Updates.isReady();
        update.visible = shown && !ready && Updates.canInstall();
        download.visible = shown && !ready && !Updates.canInstall();
        quit.visible = shown && ready;
        later.visible = shown;
        ModVersion offer = shown && !ready ? Updates.offer() : null;
        if (offer != null || ready) {
            setMessage(ready ? Updates.text("ready") : Updates.text("available", offer.toString()));
        }
        return shown;
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (!refresh()) {
            return;
        }
        Font font = UiFonts.select(Minecraft.getInstance().font);
        List<FlatButton> shown = buttons().filter(button -> button.visible).toList();
        int textWidth = font.width(getMessage());
        int buttonsWidth = shown.stream().mapToInt(AbstractWidget::getWidth).sum() + GAP * (shown.size() - 1);
        int oneRow = textWidth + TEXT_GAP + buttonsWidth + 3 * PADDING;
        boolean fits = oneRow <= screenWidth - 2 * PADDING;
        int width = fits ? oneRow : Math.max(textWidth, buttonsWidth) + 4 * PADDING;
        int height = fits ? ROW : ROW + FlatButton.HEIGHT;
        setRectangle(width, height, (screenWidth - width) / 2, TOP);
        g.fill(getX(), getY(), getRight(), getBottom(), ModalShell.SURFACE);
        g.renderOutline(getX(), getY(), getWidth(), getHeight(), ModalShell.BORDER);
        int textX = fits ? getX() + 2 * PADDING : getX() + (width - textWidth) / 2;
        g.drawString(font, getMessage(), textX, getY() + (fits ? 2 : 1) * PADDING + (fits ? 0 : 2), UiPalette.TEXT, false);
        int x = fits ? getRight() - PADDING - buttonsWidth : getX() + (width - buttonsWidth) / 2;
        for (FlatButton button : shown) {
            button.setPosition(x, getBottom() - PADDING - FlatButton.HEIGHT);
            x += button.getWidth() + GAP;
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
    }
}
