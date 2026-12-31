package com.senne.betterui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import org.jetbrains.annotations.Nullable;

record ModalShell(int x, int y, int width, int height) {
    static final int NAV_HEIGHT = 30;
    static final int BORDER = 0xFF2A303C;
    static final int SURFACE = 0xFF11141A;
    static final int DIM = 0x99000000;

    static final int MAX_WIDTH = 680;
    static final int MAX_HEIGHT = 400;
    static final int MARGIN = 8;
    private static final int MARGINS_X = 96;
    private static final int MARGINS_Y = 72;
    private static final int SMALL_MARGINS_X = 56;
    private static final int SMALL_MARGINS_Y = 40;
    private static final int MIN_MARGINS = 8;
    private static final int CONTENT_MARGIN = 10;
    private static final int MIN_TAB_PADDING = 2;
    private static final int MAX_TAB_PADDING = 8;
    private static final int HOVER_INSET = 5;
    private static final int GLYPH_HEIGHT = 8;
    private static final int SEPARATOR_SPACE = 9;
    private static final int DOT_SIZE = 5;
    private static final int DOT_GAP = 3;
    private static final int BUTTON_WIDTH = 21;
    private static final int BUTTON_GAP = 3;
    // The bar reserves room for these, so no tab moves when the values arrive or change.
    private static final String COINS_SPACE = "$999,999.00";
    private static final int ICON_GAP = 3;
    private static final String LEVEL_SPACE = "Lv. 100";
    private static final int PILL_PADDING = 5;
    private static final int PILL_GAP = 3;
    private static final int PILL_HEIGHT = 16;
    private static final double MIN_SCALE_WITH_PILLS = 0.5;
    private static final double UNHEALTHY_TPS = 15;

    // With both set, the menu serves servers without Better-UI, which cannot fill the hub page.
    private record Target(String label, @Nullable Tab hub, @Nullable Actions.Menu menu) {
        // Screens name the open view by its hub label, which can differ from the label shown here.
        boolean isActive(String active) {
            return label.equals(active) || hub != null && hub.label().equals(active);
        }
    }

    private static final List<Target> TARGETS = List.of(
            new Target("Home", Tab.OVERVIEW, null),
            new Target("Today", Tab.TODAY, Actions.Menu.TODAY),
            new Target("Wardrobe", null, Actions.Menu.WARDROBE),
            new Target("Shop", null, Actions.Menu.ECONOMY_HUB),
            new Target("RTP", null, Actions.Menu.RTP_PICKER),
            new Target("Events", Tab.EVENTS, null),
            new Target("Limits", Tab.LIMITS, Actions.Menu.BLOCK_LIMITS),
            new Target("LagWatch", Tab.LAGWATCH, null));
    private static final int SEPARATOR_BEFORE = 6;
    private static final Target COINS = new Target("Coins", null, Actions.Menu.ECONOMY_HUB);
    private static final Target LEVEL = new Target("Level", Tab.PROGRESS, null);

    // One tab per target in order; both pills are missing when the bar is too narrow to read them.
    record Nav(List<HubLayout.Rect> tabs, int separatorX, @Nullable HubLayout.Rect coins, @Nullable HubLayout.Rect level,
               HubLayout.Rect settings, HubLayout.Rect close, float scale) {
    }

    static ModalShell of(int screenWidth, int screenHeight) {
        boolean full = screenWidth >= MAX_WIDTH + 2 * MARGIN && screenHeight >= MAX_HEIGHT + 2 * MARGIN;
        int width = full ? MAX_WIDTH : Math.min(MAX_WIDTH, screenWidth - margins(screenWidth, 320, SMALL_MARGINS_X, 480, MARGINS_X));
        int height = full ? MAX_HEIGHT : Math.min(MAX_HEIGHT, screenHeight - margins(screenHeight, 240, SMALL_MARGINS_Y, 360, MARGINS_Y));
        return new ModalShell((screenWidth - width) / 2, (screenHeight - height) / 2, width, height);
    }

    // Continuous on both sides of the smallest window Minecraft supports, so resizing a compact modal never makes it jump.
    private static int margins(int size, int small, int smallMargins, int large, int fullMargins) {
        if (size < small) {
            return Math.max(MIN_MARGINS, smallMargins - (small - size) / 2);
        }
        return Math.min(fullMargins, smallMargins + (size - small) * (fullMargins - smallMargins) / (large - small));
    }

    static List<String> labels() {
        return TARGETS.stream().map(Target::label).toList();
    }

    HubLayout.Rect content() {
        int top = NAV_HEIGHT + CONTENT_MARGIN;
        return new HubLayout.Rect(x + CONTENT_MARGIN, y + top, width - 2 * CONTENT_MARGIN, height - top - CONTENT_MARGIN);
    }

    Nav nav(ToIntFunction<String> measure) {
        int available = width - 2;
        int coinsWidth = ShopArt.Icon.COIN.width() + ICON_GAP + measure.applyAsInt(COINS_SPACE) + 2 * PILL_PADDING;
        int levelWidth = measure.applyAsInt(LEVEL_SPACE) + 2 * PILL_PADDING;
        int pills = coinsWidth + levelWidth + 3 * PILL_GAP;
        int fixed = TARGETS.stream().mapToInt(target -> tabContent(target, measure)).sum() + SEPARATOR_SPACE + 2 * BUTTON_WIDTH;
        boolean showPills = available >= MIN_SCALE_WITH_PILLS * (fixed + 2 * MIN_TAB_PADDING * TARGETS.size() + pills);
        if (showPills) {
            fixed += pills;
        }
        int padding = Math.clamp((available - fixed) / (2 * TARGETS.size()), MIN_TAB_PADDING, MAX_TAB_PADDING);
        double scale = Math.min(1, (double) available / (fixed + 2 * padding * TARGETS.size()));

        List<HubLayout.Rect> tabs = new ArrayList<>();
        int offset = 0;
        int separatorX = 0;
        for (Target target : TARGETS) {
            if (tabs.size() == SEPARATOR_BEFORE) {
                separatorX = x + 1 + (int) ((offset + SEPARATOR_SPACE / 2) * scale);
                offset += SEPARATOR_SPACE;
            }
            int left = (int) (offset * scale);
            offset += tabContent(target, measure) + 2 * padding;
            tabs.add(new HubLayout.Rect(x + 1 + left, y + 1, (int) (offset * scale) - left, NAV_HEIGHT - 2));
        }

        // Each pill is as wide as its value and starts at the right, so the room it does not need is empty bar.
        HeaderStats stats = ClientUi.header();
        String coins = amount(stats.coins());
        if (!coins.isEmpty()) {
            coinsWidth = Math.min(coinsWidth, ShopArt.Icon.COIN.width() + ICON_GAP + measure.applyAsInt(coins) + 2 * PILL_PADDING);
        }
        if (!stats.level().isEmpty()) {
            levelWidth = Math.min(levelWidth, measure.applyAsInt(stats.level()) + 2 * PILL_PADDING);
        }
        int levelStart = 2 * BUTTON_WIDTH + PILL_GAP;
        int coinsStart = levelStart + levelWidth + PILL_GAP;
        int pillHeight = (int) Math.round(PILL_HEIGHT * scale);
        return new Nav(List.copyOf(tabs), separatorX,
                showPills ? fromRight(coinsStart, coinsWidth, pillHeight, scale) : null,
                showPills ? fromRight(levelStart, levelWidth, pillHeight, scale) : null,
                fromRight(BUTTON_WIDTH, BUTTON_WIDTH, NAV_HEIGHT - 2, scale),
                fromRight(0, BUTTON_WIDTH, NAV_HEIGHT - 2, scale), (float) scale);
    }

    // Always reserves room for the warning dot, so no tab moves when the TPS drop.
    private static int tabContent(Target target, ToIntFunction<String> measure) {
        return measure.applyAsInt(target.label()) + (showsHealth(target) ? DOT_GAP + DOT_SIZE : 0);
    }

    private static boolean showsHealth(Target target) {
        return target.hub() == Tab.LAGWATCH;
    }

    // Start and width are unscaled; the height is final and centered in the bar.
    private HubLayout.Rect fromRight(int start, int areaWidth, int areaHeight, double scale) {
        int near = (int) (start * scale);
        int far = (int) ((start + areaWidth) * scale);
        return new HubLayout.Rect(x + width - 1 - far, y + (NAV_HEIGHT - areaHeight) / 2, far - near, areaHeight);
    }

    HubLayout.Rect hubArea(Tab tab, ToIntFunction<String> measure) {
        for (int i = 0; i < TARGETS.size(); i++) {
            if (TARGETS.get(i).hub() == tab) {
                return nav(measure).tabs().get(i);
            }
        }
        throw new IllegalArgumentException("The shell does not link " + tab);
    }

    HubLayout.Rect settingsArea(ToIntFunction<String> measure) {
        return nav(measure).settings();
    }

    HubLayout.Rect closeArea(ToIntFunction<String> measure) {
        return nav(measure).close();
    }

    void draw(GuiGraphics g, Font original, String active, int mouseX, int mouseY) {
        draw(g, original, active, mouseX, mouseY, true);
    }

    /** Without the coins while the balance would give away a result that is still to come. */
    void draw(GuiGraphics g, Font original, String active, int mouseX, int mouseY, boolean coins) {
        g.fill(0, 0, g.guiWidth(), g.guiHeight(), DIM);
        drawWindow(g, original, active, mouseX, mouseY, coins);
    }

    /** All but the dimmed background, which stands still while the window opens. */
    void drawWindow(GuiGraphics g, Font original, String active, int mouseX, int mouseY, boolean coins) {
        Font font = UiFonts.select(original);
        drawPanel(g);

        Nav nav = nav(font::width);
        HeaderStats stats = ClientUi.header();
        Target hovered = coins ? targetAt(nav, stats, mouseX, mouseY) : null;
        for (int i = 0; i < TARGETS.size(); i++) {
            Target target = TARGETS.get(i);
            drawTab(g, font, target, nav.tabs().get(i), nav.scale(), target.isActive(active), target == hovered, stats.tps());
            if (target.isActive(active)) {
                HubLayout.Rect line = Motion.slide("nav", nav.tabs().get(i));
                g.fill(line.x(), line.bottom() - 1, line.right(), line.bottom() + 1, UiPalette.CYAN);
            }
        }
        int middle = y + NAV_HEIGHT / 2;
        g.fill(nav.separatorX(), middle - HOVER_INSET, nav.separatorX() + 1, middle + HOVER_INSET, UiPalette.BORDER);
        boolean balance = coins && showsPill(nav.coins(), stats.coins());
        Motion.pill(balance ? nav.coins() : null);
        if (balance) {
            String value = Motion.balance(amount(stats.coins()));
            g.pose().pushPose();
            g.pose().translate(0, -Motion.bump(), 0);
            drawPill(g, font, ShopArt.Icon.COIN, value, nav.coins(), nav.scale(), Motion.bumpColor(UiPalette.GOLD),
                    hovered == COINS && available(COINS));
            g.pose().popPose();
        }
        if (showsPill(nav.level(), stats.level())) {
            drawPill(g, font, null, stats.level(), nav.level(), nav.scale(), UiPalette.TEXT, hovered == LEVEL && available(LEVEL));
        }
        if (coins) {
            float over = Motion.hover(nav.settings(), nav.settings().contains(mouseX, mouseY));
            drawButton(g, ShopArt.Icon.GEAR, nav.settings(), nav.scale(), Motion.mix(UiPalette.RAISED, UiPalette.HOVER, over), UiPalette.TEXT);
        } else {
            // Opening another page would show the settled balance before the coin lands.
            g.fill(x + 1, y + 1, nav.close().x(), y + NAV_HEIGHT - 1, DIM);
        }
        float closing = Motion.hover(nav.close(), nav.close().contains(mouseX, mouseY));
        drawButton(g, ShopArt.Icon.CROSS, nav.close(), nav.scale(), Motion.mix(UiPalette.CLOSE_FILL, UiPalette.CLOSE_HOVER, closing), 0xFFFFFFFF);
    }

    private void drawPanel(GuiGraphics g) {
        g.fillGradient(x, y, x + width, y + height, UiPalette.PANEL_TOP, UiPalette.PANEL_BOTTOM);
        ShopArt.outline(g, new HubLayout.Rect(x, y, width, height), UiPalette.BORDER);
        g.fill(x + 1, y + NAV_HEIGHT - 1, x + width - 1, y + NAV_HEIGHT, UiPalette.BORDER);
    }

    private static void drawTab(GuiGraphics g, Font font, Target target, HubLayout.Rect area, float scale,
                                boolean current, boolean pointed, @Nullable Double tps) {
        boolean enabled = available(target);
        boolean hovered = enabled && pointed;
        float lit = Motion.hover(area, hovered);
        if (lit > 0) {
            g.fill(area.x(), area.y() + HOVER_INSET, area.right(), area.bottom() - HOVER_INSET,
                    MenuPainter.alpha(UiPalette.HOVER, Math.round((UiPalette.HOVER >>> 24) * lit)));
        }
        int color = current ? UiPalette.CYAN : !enabled ? UiPalette.DISABLED : Motion.mix(UiPalette.MUTED, UiPalette.TEXT, lit);
        boolean warning = showsHealth(target) && tps != null && tps < UNHEALTHY_TPS;
        int dotSpace = warning ? Math.round((DOT_GAP + DOT_SIZE) * scale) : 0;
        HubLayout.Rect label = new HubLayout.Rect(area.x(), area.y(), area.width() - dotSpace, area.height());
        drawText(g, font, target.label(), label, scale, color);
        if (warning) {
            int size = Math.max(3, Math.round(DOT_SIZE * scale));
            int left = Math.round(label.x() + (label.width() + font.width(target.label()) * scale) / 2 + DOT_GAP * scale);
            int top = area.y() + (area.height() - size) / 2;
            g.fill(left + 1, top, left + size - 1, top + size, UiPalette.RED);
            g.fill(left, top + 1, left + size, top + size - 1, UiPalette.RED);
        }
    }

    /** The coin says what it is, so only a currency with another name keeps its unit. */
    private static String amount(String coins) {
        ShopFacts.Money money = ShopFacts.Money.of(coins);
        return money.unit().matches("coins?") ? money.amount() : coins;
    }

    private static void drawPill(GuiGraphics g, Font font, @Nullable ShopArt.Icon icon, String value, HubLayout.Rect area, float scale,
                                 int color, boolean hovered) {
        UiPalette.tile(g, area.x(), area.y(), area.width(), area.height(), hovered);
        int before = icon == null ? 0 : icon.width() + ICON_GAP;
        float size = Math.min(scale, (area.width() - 2 * PILL_PADDING * scale) / (before + font.width(value)));
        int lead = Math.round(before * size);
        if (icon != null) {
            float left = area.x() + (area.width() - (before + font.width(value)) * size) / 2;
            drawIcon(g, icon, left, area.y() + (area.height() - icon.height() * size) / 2, size, color);
        }
        drawText(g, font, value, new HubLayout.Rect(area.x() + lead, area.y(), area.width() - lead, area.height()), size, color);
    }

    /** A tile as high as the pills; the area around it can be clicked too. */
    private static void drawButton(GuiGraphics g, ShopArt.Icon icon, HubLayout.Rect area, float scale, int fill, int color) {
        int height = Math.round(PILL_HEIGHT * scale);
        int gap = Math.round(BUTTON_GAP * scale);
        HubLayout.Rect tile = new HubLayout.Rect(area.x(), area.y() + (area.height() - height) / 2, area.width() - gap, height);
        ShopArt.panel(g, tile, fill, 0);
        drawIcon(g, icon, tile.x() + (tile.width() - icon.width() * scale) / 2, tile.y() + (tile.height() - icon.height() * scale) / 2,
                scale, color);
    }

    // Starts on a whole pixel, just as the text.
    private static void drawIcon(GuiGraphics g, ShopArt.Icon icon, float x, float y, float scale, int color) {
        g.pose().pushPose();
        g.pose().translate(Math.round(x), Math.round(y), 0);
        g.pose().scale(scale, scale, 1);
        ShopArt.icon(g, icon, 0, 0, 1, color);
        g.pose().popPose();
    }

    // Starts on a whole pixel, so unscaled text stays crisp.
    private static void drawText(GuiGraphics g, Font font, String text, HubLayout.Rect area, float scale, int color) {
        g.pose().pushPose();
        g.pose().translate(Math.round(area.x() + (area.width() - font.width(text) * scale) / 2),
                Math.round(area.y() + (area.height() - GLYPH_HEIGHT * scale) / 2), 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(font, text, 0, 0, color, false);
        g.pose().popPose();
    }

    /** Whether the bar of a window this size shows exactly this amount of coins right now. */
    static boolean showsCoins(int screenWidth, int screenHeight, Font font, String amount) {
        return ClientUi.header().coins().equals(amount) && showsCoinPill(screenWidth, screenHeight, font);
    }

    static boolean showsCoinPill(int screenWidth, int screenHeight, Font font) {
        return showsPill(of(screenWidth, screenHeight).nav(UiFonts.select(font)::width).coins(), ClientUi.header().coins());
    }

    private static boolean showsPill(@Nullable HubLayout.Rect area, String value) {
        return area != null && !value.isEmpty();
    }

    @Nullable
    private static Target targetAt(Nav nav, HeaderStats stats, double x, double y) {
        for (int i = 0; i < TARGETS.size(); i++) {
            if (nav.tabs().get(i).contains(x, y)) {
                return TARGETS.get(i);
            }
        }
        if (showsPill(nav.coins(), stats.coins()) && nav.coins().contains(x, y)) {
            return COINS;
        }
        return showsPill(nav.level(), stats.level()) && nav.level().contains(x, y) ? LEVEL : null;
    }

    boolean click(double x, double y, Runnable close, Runnable settings) {
        return click(x, y, close, settings, true);
    }

    /** While the result is pending the only active control in the bar is Close. */
    boolean click(double x, double y, Runnable close, Runnable settings, boolean coins) {
        Minecraft minecraft = Minecraft.getInstance();
        Nav nav = nav(UiFonts.select(minecraft.font)::width);
        if (nav.close().contains(x, y)) {
            playClick(minecraft);
            close.run();
            ClientUi.forgetCursor();
            return true;
        }
        if (!coins) {
            return false;
        }
        if (nav.settings().contains(x, y)) {
            playClick(minecraft);
            settings.run();
            return true;
        }
        Target target = targetAt(nav, ClientUi.header(), x, y);
        if (target == null) {
            return false;
        }
        if (available(target)) {
            playClick(minecraft);
            open(minecraft, target);
        }
        return true;
    }

    private static void playClick(Minecraft minecraft) {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }

    private static void open(Minecraft minecraft, Target target) {
        if (!opensHub(minecraft.getConnection(), target)) {
            ClientUi.openMenu(target.menu().command());
        } else if (minecraft.screen instanceof BetterUiScreen hub) {
            // The open hub already holds the snapshot every tab shares.
            hub.select(target.hub());
        } else if (Network.request(target.hub())) {
            ClientUi.open(target.hub());
        }
    }

    private static boolean available(Target target) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection == null) {
            return false;
        }
        return opensHub(connection, target)
                || target.menu() != null && HubContent.canOpen(connection.getCommands().getRoot(), target.menu());
    }

    private static boolean opensHub(ClientPacketListener connection, Target target) {
        return target.hub() != null && connection.hasChannel(Network.RequestSnapshotPayload.TYPE);
    }
}
