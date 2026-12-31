package com.senne.betterui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public class BetterUiScreen extends Screen {
    private static final int BUTTON_HEIGHT = 20;
    private static final int BAR_HEIGHT = 4;
    private static final List<Tab> SHELL_TABS = List.of(Tab.OVERVIEW, Tab.TODAY, Tab.EVENTS, Tab.LIMITS, Tab.LAGWATCH);
    private static final int SCROLL_STEP = 24;
    private static final int RESPONSE_TIMEOUT_TICKS = 100;
    private static final int REFRESH_INTERVAL_TICKS = 100;
    private static final int ACTION_REFRESH_TICKS = 20;
    private static final int ITEM_SIZE = 16;
    private static final int CHOICE_Z = 200;
    private static final Set<Integer> ACTIVATING = Set.of(InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER, InputConstants.KEY_SPACE);
    private static final String ELLIPSIS = "...";

    private final List<Hit> hits = new ArrayList<>();
    private final TodayView todayView = new TodayView();
    private final EventsView eventsView = new EventsView();
    private final LimitsView limitsView = new LimitsView();
    private final LagWatchView lagWatchView = new LagWatchView();
    private Tab tab;
    private JsonObject root;
    private String problem;
    // Whoever opens this screen has already requested the first snapshot.
    private int pendingTicks = RESPONSE_TIMEOUT_TICKS;
    private int refreshTicks = REFRESH_INTERVAL_TICKS;
    private long countedAt;
    private ModalShell shell;
    private HubLayout layout;
    private double scroll;
    private int contentHeight;
    private boolean draggingThumb;
    private double thumbGrab;
    private GuiGraphics graphics;
    private int mouseX;
    private int mouseY;
    @Nullable
    private Choice choice;
    // The activating keys that did their work and are still down, so their repeats must not do more.
    private final Set<Integer> spentKeys = new HashSet<>();
    private boolean returning;
    @Nullable
    private NativeMenuScreen.MousePress openedBy;
    private long openedBySettles;
    // Only while the click runs its hit.
    @Nullable
    private NativeMenuScreen.MousePress clicking;

    /** The area is the visible part on the screen; content is the whole part of the page, also when scrolled out of view. */
    record Hit(HubLayout.Rect area, HubLayout.Rect content, String label, List<String> tip, @Nullable Runnable action) {
        Hit(HubLayout.Rect area, Runnable action) {
            this(area, area, "", List.of(), action);
        }
    }

    // Every frame makes the hits again, so the choice of the keyboard is a label and how many hits before it have the same one.
    private record Choice(String label, int earlier) {
    }

    public BetterUiScreen(Tab tab) {
        super(Component.literal("Better UI"));
        this.tab = tab;
    }

    public void update(String json) {
        pendingTicks = 0;
        try {
            root = JsonParser.parseString(json).getAsJsonObject();
            countedAt = Util.getMillis();
            problem = null;
        } catch (JsonParseException | IllegalStateException e) {
            problem = "Invalid server data";
        }
    }

    @Override
    protected void init() {
        font = UiFonts.select(font);
        shell = ModalShell.of(width, height);
        layout = HubLayout.of(width, height);
        scroll = layout.clampScroll(scroll, contentHeight);
        draggingThumb = false;
        for (Tab target : SHELL_TABS) {
            addRenderableWidget(new ShellLink(shell.hubArea(target, font::width), shellLabel(target), () -> select(target)));
        }
        addRenderableWidget(new ShellLink(shell.settingsArea(font::width), "Settings", this::openSettings));
        addRenderableWidget(new ShellLink(shell.closeArea(font::width), "Close", this::onClose));
    }

    private void openSettings() {
        minecraft.setScreen(new BetterUiConfigScreen(this));
    }

    // Snapshots only reach the open screen, so coming back must not wait for one that arrived in the meantime.
    @Override
    public void removed() {
        pendingTicks = 0;
        refreshTicks = 0;
        returning = true;
        limitsView.leave();
    }

    // The key that closed the screen before this one can still be down.
    @Override
    public void added() {
        long window = Minecraft.getInstance().getWindow().getWindow();
        spentKeys.clear();
        ACTIVATING.stream().filter(key -> InputConstants.isKeyDown(window, key)).forEach(spentKeys::add);
    }

    // The first link is Home, so its focus would let Enter leave the page that the player comes back to.
    @Override
    protected void setInitialFocus() {
        if (!returning) {
            super.setInitialFocus();
        }
        returning = false;
    }

    @Override
    public void tick() {
        if (pendingTicks > 0 && --pendingTicks == 0) {
            problem = "No server response";
        }
        advanceCountdowns();
        // All tabs share one snapshot. Refresh asynchronous results even on an idle screen.
        if (pendingTicks == 0 && --refreshTicks <= 0) {
            requestSnapshot();
        }
    }

    private void advanceCountdowns() {
        long seconds = (Util.getMillis() - countedAt) / 1000;
        if (root == null || seconds <= 0) {
            return;
        }
        countedAt += seconds * 1000;
        JsonObject events = HubData.section(root, "events");
        countDown(events, "remaining", seconds);
        countDown(events, "next", seconds);
        countDown(HubData.section(root, "rtp"), "cooldown", seconds);
    }

    private static void countDown(JsonObject section, String key, long seconds) {
        HubData.number(section, key).ifPresent(value -> section.addProperty(key, Math.max(0, value - seconds)));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    void select(Tab target) {
        if (tab != target) {
            if (tab == Tab.EVENTS) {
                eventsView.leave();
            }
            if (tab == Tab.LIMITS) {
                limitsView.leave();
            }
            tab = target;
            choice = null;
            scroll = 0;
            draggingThumb = false;
            hits.clear();
        }
    }

    void action(String action, String arg) {
        if (opensDailyRewards(action, arg)) {
            NativeMenuScreen.openingBy(clicking);
        }
        Network.action(action, arg);
        // The server answers right away, which can be before a scan or teleport has a result.
        refreshTicks = Math.min(refreshTicks, ACTION_REFRESH_TICKS);
    }

    // Older servers open the same menu by its name.
    private static boolean opensDailyRewards(String action, String arg) {
        return action.equals("today_claim") || action.equals("menu") && arg.equals(Actions.Menu.DAILY_REWARD.id());
    }

    private void requestSnapshot() {
        refreshTicks = REFRESH_INTERVAL_TICKS;
        boolean sent = Network.request(tab);
        pendingTicks = sent ? RESPONSE_TIMEOUT_TICKS : 0;
        problem = sent ? null : "Not supported here";
    }

    /** The second half of the double-click that opened this page must not press what the page shows in that place. */
    void openedBy(NativeMenuScreen.MousePress press) {
        openedBy = press;
        openedBySettles = Long.MAX_VALUE;
    }

    private boolean finishesDoubleClick(double x, double y) {
        return openedBy != null && Util.getMillis() < openedBySettles && openedBy.near(x, y);
    }

    private static String shellLabel(Tab tab) {
        return switch (tab) {
            case OVERVIEW -> "Home";
            case TODAY -> "Today";
            case EVENTS -> "Events";
            case LIMITS -> "Limits";
            case LAGWATCH -> "LagWatch";
            // Only the level pill links to Progress, so no entry is current there.
            case PROGRESS -> "";
        };
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, ModalShell.DIM);
        try (Motion.Scope opening = Motion.window(g, shell)) {
            shell.drawWindow(g, font, shellLabel(tab), mouseX, mouseY, true);
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Motion.frame();
        if (root != null) {
            Motion.page(tab);
        }
        super.render(g, mouseX, mouseY, partialTick);
        this.graphics = g;
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        hits.clear();
        Hit chosen = null;
        HubLayout.Rect view = layout.viewport();
        Motion.Scope opening = Motion.content(g, shell);
        g.enableScissor(view.x(), view.y(), view.right(), view.bottom());
        if (root == null) {
            contentHeight = 0;
            String notice = fit(problem != null ? problem : "Loading...", view.width());
            g.drawString(font, notice, view.x() + (view.width() - font.width(notice)) / 2, view.y() + (view.height() - font.lineHeight) / 2,
                    problem != null ? UiPalette.RED : UiPalette.MUTED, false);
        } else {
            int originY = layout.originY(scroll);
            if (tab == Tab.OVERVIEW) {
                HomeView.stage(g, root, view, view.y() - originY, mouseX, mouseY);
            }
            g.pose().pushPose();
            g.pose().translate(view.x(), originY, 0);
            contentHeight = drawTab(layout.contentWidth(), view.height());
            chosen = chosen();
            if (chosen == null) {
                choice = null;
            } else {
                HubLayout.Rect area = chosen.content();
                g.pose().translate(0, 0, CHOICE_Z);
                g.renderOutline(area.x(), area.y(), area.width(), area.height(), UiPalette.CYAN);
            }
            g.pose().popPose();
        }
        g.disableScissor();
        this.graphics = null;
        scroll = layout.clampScroll(scroll, contentHeight);
        renderScrollbar(g);
        if (root != null && problem != null) {
            g.drawString(font, fit(problem, view.width()), view.x(), view.bottom() + 1, UiPalette.RED, false);
        }
        opening.close();
        if (Motion.panelShown() == 1) {
            Motion.overlay(g, font);
            renderTip(g, chosen);
        }
        // A click that waited for the first frame was still aimed at the menu before this page.
        if (openedBySettles == Long.MAX_VALUE) {
            openedBySettles = Util.getMillis() + NativeMenuScreen.DOUBLE_CLICK_MILLIS;
        }
    }

    private void renderTip(GuiGraphics g, @Nullable Hit chosen) {
        Hit target = chosen != null ? chosen : hitAt(hits, mouseX, mouseY).orElse(null);
        if (target == null || target.tip().isEmpty()) {
            return;
        }
        HubLayout.Rect area = target.area();
        g.renderComponentTooltip(font, target.tip().stream().<Component>map(Component::literal).toList(),
                chosen == null ? mouseX : area.x() + area.width() / 2, chosen == null ? mouseY : area.bottom());
    }

    private int drawTab(int width, int height) {
        return switch (tab) {
            case OVERVIEW -> HomeView.draw(this, root, width, height);
            case TODAY -> todayView.draw(this, root, width, height);
            case EVENTS -> eventsView.draw(this, root, width, height);
            case PROGRESS -> HubContent.progress(this, root, width);
            case LIMITS -> limitsView.draw(this, root, width, height);
            case LAGWATCH -> lagWatchView.draw(this, root, width, height);
        };
    }

    private void renderScrollbar(GuiGraphics g) {
        if (layout.maxScroll(contentHeight) == 0) {
            return;
        }
        HubLayout.Rect track = layout.track();
        HubLayout.Rect thumb = layout.thumb(scroll, contentHeight);
        g.fill(track.x(), track.y(), track.right(), track.bottom(), UiPalette.BACKDROP);
        g.fill(thumb.x(), thumb.y(), thumb.right(), thumb.bottom(),
                draggingThumb || thumb.contains(mouseX, mouseY) ? UiPalette.CYAN : UiPalette.BORDER);
    }

    Font font() {
        return font;
    }

    /** Only while a tab is drawn, with the pose already in content coordinates; clipping ignores that pose. */
    GuiGraphics graphics() {
        return graphics;
    }

    /** Whether the mouse is on the visible part of this area of the page. */
    boolean pointed(HubLayout.Rect content) {
        return layout.toScreen(content, scroll).contains(mouseX, mouseY);
    }

    public void text(String value, int x, int y, int maxWidth, int color) {
        graphics.drawString(font, fit(value, maxWidth), x, y, 0xFF000000 | color, false);
    }

    public void card(int x, int y, int w, int h) {
        UiPalette.tile(graphics, x, y, w, h, false);
    }

    public void bar(int x, int y, int width, double fraction) {
        bar(x, y, width, fraction, UiPalette.CYAN);
    }

    public void bar(int x, int y, int width, double fraction, int color) {
        double clamped = Math.max(0, Math.min(1, fraction));
        graphics.fill(x, y, x + width, y + BAR_HEIGHT, UiPalette.BACKDROP);
        graphics.fill(x, y, x + (int) Math.round(width * clamped), y + BAR_HEIGHT, color);
    }

    void fill(int x, int y, int width, int height, int color) {
        graphics.fill(x, y, x + width, y + height, color);
    }

    void icon(String itemId, int x, int y, int size) {
        ResourceLocation id = ResourceLocation.tryParse(itemId);
        if (id == null) {
            return;
        }
        float scale = (float) size / ITEM_SIZE;
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        graphics.pose().scale(scale, scale, scale);
        graphics.renderItem(new ItemStack(BuiltInRegistries.ITEM.get(id)), 0, 0);
        graphics.pose().popPose();
    }

    /** Draws a widget that is placed in content coordinates. */
    void widget(AbstractWidget widget) {
        widget.render(graphics, mouseX - layout.viewport().x(), mouseY - layout.originY(scroll), 0);
    }

    void hit(int x, int y, int width, int height, Runnable onClick) {
        hit(new HubLayout.Rect(x, y, width, height), "", List.of(), onClick);
    }

    /** The last of two overlapping areas gets the mouse and the keyboard skips an empty label; without an action it only explains. */
    void hit(HubLayout.Rect content, String label, List<String> tip, @Nullable Runnable onClick) {
        hits.add(new Hit(layout.toScreen(content, scroll), content, label, tip, onClick));
    }

    public void button(String label, int x, int y, int width, boolean enabled, Runnable onClick) {
        HubLayout.Rect area = new HubLayout.Rect(x, y, width, BUTTON_HEIGHT);
        boolean hovered = enabled && pointed(area);
        // Cards use the resting surface, so a usable button needs the brighter one to stand out on them.
        UiPalette.tile(graphics, x, y, width, BUTTON_HEIGHT, enabled);
        if (hovered) {
            graphics.renderOutline(x, y, width, BUTTON_HEIGHT, UiPalette.CYAN);
        }
        String fitted = fit(label, width - 8);
        int color = !enabled ? UiPalette.DISABLED : hovered ? UiPalette.TEXT : UiPalette.CYAN;
        graphics.drawString(font, fitted, x + (width - font.width(fitted)) / 2, y + (BUTTON_HEIGHT - font.lineHeight) / 2 + 1, color, false);
        if (enabled) {
            hit(area, label, List.of(), onClick);
        }
    }

    private String fit(String value, int maxWidth) {
        if (font.width(value) <= maxWidth) {
            return value;
        }
        int room = maxWidth - font.width(ELLIPSIS);
        return room < 0 ? "" : font.plainSubstrByWidth(value, room) + ELLIPSIS;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        choice = null;
        if (button == InputConstants.MOUSE_BUTTON_LEFT) {
            if (finishesDoubleClick(x, y)) {
                return true;
            }
            Motion.press(x, y);
            if (shell.click(x, y, this::onClose, this::openSettings)) {
                return true;
            }
            HubLayout.Rect track = layout.track();
            if (layout.maxScroll(contentHeight) > 0 && new HubLayout.Rect(track.x() - 2, track.y(), track.width() + 4, track.height()).contains(x, y)) {
                HubLayout.Rect thumb = layout.thumb(scroll, contentHeight);
                boolean onThumb = y >= thumb.y() && y < thumb.bottom();
                thumbGrab = onThumb ? y - thumb.y() : thumb.height() / 2.0;
                draggingThumb = true;
                scroll = layout.scrollForThumbTop(y - thumbGrab, contentHeight);
                return true;
            }
            if (tab == Tab.EVENTS && layout.viewport().contains(x, y)
                    && eventsView.click(this, x - layout.viewport().x(), y - layout.originY(scroll))) {
                return true;
            }
            Optional<Hit> hit = hitAt(hits, x, y);
            if (hit.isPresent()) {
                clicking = new NativeMenuScreen.MousePress(shellLabel(tab), x, y, Util.getMillis());
                try {
                    press(hit.get());
                } finally {
                    clicking = null;
                }
                return true;
            }
        }
        return super.mouseClicked(x, y, button);
    }

    static Optional<Hit> hitAt(List<Hit> hits, double x, double y) {
        return hits.reversed().stream().filter(hit -> hit.area().contains(x, y)).findFirst();
    }

    private void press(Hit hit) {
        if (hit.action() == null) {
            return;
        }
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        hit.action().run();
    }

    @Override
    public void mouseMoved(double x, double y) {
        choice = null;
        super.mouseMoved(x, y);
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dragX, double dragY) {
        if (draggingThumb && button == InputConstants.MOUSE_BUTTON_LEFT) {
            scroll = layout.scrollForThumbTop(y - thumbGrab, contentHeight);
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
        if (!draggingThumb && layout.panel().contains(x, y)) {
            choice = null;
            scroll = layout.clampScroll(scroll - scrollY * SCROLL_STEP, contentHeight);
            return true;
        }
        return super.mouseScrolled(x, y, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == InputConstants.KEY_ESCAPE && tab != Tab.OVERVIEW) {
            select(Tab.OVERVIEW);
            return true;
        }
        if (keyCode == InputConstants.KEY_TAB && hasControlDown()) {
            Tab[] tabs = Tab.values();
            select(tabs[Math.floorMod(tab.ordinal() + (hasShiftDown() ? -1 : 1), tabs.length)]);
            return true;
        }
        if (spentKeys.contains(keyCode)) {
            return true;
        }
        if (tab == Tab.EVENTS && eventsView.keyPressed(this, keyCode, scanCode, modifiers)) {
            return true;
        }
        if (keyCode == InputConstants.KEY_F5) {
            if (pendingTicks == 0) {
                requestSnapshot();
            }
            return true;
        }
        int page = Math.max(SCROLL_STEP, layout.viewport().height() - SCROLL_STEP);
        double target;
        switch (keyCode) {
            case InputConstants.KEY_PAGEUP -> target = scroll - page;
            case InputConstants.KEY_PAGEDOWN -> target = scroll + page;
            case InputConstants.KEY_HOME -> target = 0;
            case InputConstants.KEY_END -> target = layout.maxScroll(contentHeight);
            default -> {
                if (choosesOrPresses(keyCode)) {
                    return true;
                }
                if (getFocused() instanceof ShellLink) {
                    spend(keyCode);
                }
                return super.keyPressed(keyCode, scanCode, modifiers);
            }
        }
        // The choice would stay behind out of view, where Enter must not press it.
        choice = null;
        scroll = layout.clampScroll(target, contentHeight);
        return true;
    }

    private boolean choosesOrPresses(int keyCode) {
        return switch (keyCode) {
            case InputConstants.KEY_LEFT -> choose(-1, 0);
            case InputConstants.KEY_RIGHT -> choose(1, 0);
            case InputConstants.KEY_UP -> choose(0, -1);
            case InputConstants.KEY_DOWN -> choose(0, 1);
            default -> ACTIVATING.contains(keyCode) && pressChosen(keyCode);
        };
    }

    private boolean pressChosen(int keyCode) {
        Hit chosen = chosen();
        if (chosen == null) {
            return false;
        }
        spend(keyCode);
        HubLayout.Rect area = chosen.area();
        Motion.press(area.x() + area.width() / 2.0, area.y() + area.height() / 2.0);
        press(chosen);
        return true;
    }

    private void spend(int keyCode) {
        if (ACTIVATING.contains(keyCode)) {
            spentKeys.add(keyCode);
        }
    }

    @Nullable
    private Hit chosen() {
        return choice == null ? null : labelled(choice.label()).skip(choice.earlier()).findFirst().orElse(null);
    }

    private Stream<Hit> labelled(String label) {
        return hits.stream().filter(hit -> hit.label().equals(label));
    }

    /** Moves the choice like the arrows of {@link NativeMenuScreen} do; false when the page has nothing to choose. */
    private boolean choose(int stepX, int stepY) {
        List<Hit> stops = hits.stream().filter(hit -> !hit.label().isEmpty()).toList();
        if (stops.isEmpty()) {
            return false;
        }
        Hit from = chosen();
        Hit best = null;
        if (from == null) {
            best = stops.stream().filter(hit -> hit.area().width() > 0 && hit.area().height() > 0).findFirst().orElse(stops.getFirst());
        } else {
            int bestCost = Integer.MAX_VALUE;
            for (Hit hit : stops) {
                int dx = middleX(hit) - middleX(from);
                int dy = middleY(hit) - middleY(from);
                int forward = dx * stepX + dy * stepY;
                int cost = forward + 3 * (Math.abs(dx * stepY) + Math.abs(dy * stepX));
                if (forward > 0 && cost < bestCost) {
                    bestCost = cost;
                    best = hit;
                }
            }
        }
        if (best != null) {
            choose(best);
        }
        return true;
    }

    private static int middleX(Hit hit) {
        return hit.content().x() + hit.content().width() / 2;
    }

    private static int middleY(Hit hit) {
        return hit.content().y() + hit.content().height() / 2;
    }

    private void choose(Hit hit) {
        setFocused(null);
        choice = new Choice(hit.label(), labelled(hit.label()).toList().indexOf(hit));
        HubLayout.Rect area = hit.content();
        scroll = layout.clampScroll(Math.min(area.y(), Math.max(scroll, area.bottom() - layout.viewport().height())), contentHeight);
        minecraft.getNarrator().sayNow(String.join(". ", Stream.concat(Stream.of(hit.label()), hit.tip().stream()).toList()));
    }

    // Whatever takes the keyboard ends the choice, also the answer box, which only clears the focus of the page.
    @Override
    public void setFocused(@Nullable GuiEventListener listener) {
        choice = null;
        super.setFocused(listener);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        spentKeys.remove(keyCode);
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        // The space that pressed a button is not part of an answer.
        if (character == ' ' && spentKeys.contains(InputConstants.KEY_SPACE)) {
            return true;
        }
        return tab == Tab.EVENTS && eventsView.charTyped(character, modifiers) || super.charTyped(character, modifiers);
    }

    // The shell draws these links and handles their clicks before any widget; this adds only focus and keyboard use.
    private static final class ShellLink extends AbstractButton {
        private final Runnable action;

        ShellLink(HubLayout.Rect area, String label, Runnable action) {
            super(area.x(), area.y(), area.width(), area.height(), Component.literal(label));
            this.action = action;
        }

        @Override
        public void onPress() {
            action.run();
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            if (isFocused() && Motion.panelShown() == 1) {
                g.renderOutline(getX(), getY(), getWidth(), getHeight(), UiPalette.CYAN);
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }
}
