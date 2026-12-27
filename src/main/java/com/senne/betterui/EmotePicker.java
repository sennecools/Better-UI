package com.senne.betterui;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/** Adds a popup with GIFs, stickers and emoji to the chat screen, opened from a button beside the input. */
@EventBusSubscriber(modid = "betterui", value = Dist.CLIENT)
final class EmotePicker {
    static final int GOLD = 0xFFF59E0B;
    static final int RED = 0xFFF87171;
    static final int MUTED = 0xFF8D95A5;
    private static final int MAX_WIDTH = 212;
    private static final int MAX_HEIGHT = 212;
    private static final int PADDING = 6;
    private static final int GAP = 4;
    private static final int TAB_HEIGHT = 16;
    private static final int SEARCH_HEIGHT = 16;
    private static final int FOOTER_HEIGHT = 26;
    private static final int PREVIEW = 20;
    private static final int EMOJI_CELL = 20;
    private static final int EMOJI = 16;
    private static final int LARGE_STICKER = 40;
    private static final int SMALL_STICKER = 32;
    // Fewer large stickers in a row than this means the screen is narrow.
    private static final int STICKER_COLUMNS = 4;
    private static final int GIF_COLUMNS = 2;
    private static final int MIN_GIF_HEIGHT = 24;
    private static final int MAX_GIF_HEIGHT = 120;
    // The height of a GIF compared to its width until its preview is loaded.
    private static final float GIF_RATIO = 0.6F;
    private static final int SCROLL = 24;
    static final int INPUT_ROW = 14;
    private static final int TOGGLE = 12;
    static final int MARGIN = 2;
    static final int NO_KEY = 0;
    // Above the command suggestions at 200 and below the vanilla tooltips at 400.
    static final int DEPTH = 300;
    private static final String[] SMILEY = {
            "..####..",
            ".#....#.",
            "#.#..#.#",
            "#......#",
            "#.#..#.#",
            "#..##..#",
            ".#....#.",
            "..####.."};
    private static final String[] MAGNIFIER = {
            ".###...",
            "#...#..",
            "#...#..",
            "#...#..",
            ".###...",
            "....##.",
            ".....##"};
    private static final String[] STAR = {
            "...#...",
            "...#...",
            "#######",
            ".#####.",
            "..###..",
            ".##.##.",
            ".#...#."};

    @Nullable
    private static EmotePicker current;

    private final ChatScreen screen;
    private final EditBox input;
    private final int inputWidth;
    private final HubLayout.Rect toggle;
    private final HubLayout.Rect popup;
    private final HubLayout.Rect tabs;
    private final HubLayout.Rect searchBar;
    private final HubLayout.Rect viewport;
    private final HubLayout.Rect footer;
    private final ExpressionGrid grid;
    private final int sticker;
    // Remembered here because a preview that is out of view can be evicted, which must not move the others.
    private final Map<String, Float> gifRatios = new HashMap<>();
    private ExpressionTab tab = ExpressionTab.EMOJI;
    private String prompt = "";
    private Font font;
    private EditBox search;
    private boolean enabled;
    private boolean open;
    private int closingKey = NO_KEY;
    private int lastMouseX;
    private int lastMouseY;
    @Nullable
    private ExpressionTab.Item pointed;

    private EmotePicker(ChatScreen screen, EditBox input) {
        this.screen = screen;
        this.input = input;
        inputWidth = input.getWidth();
        int right = screen.width - MARGIN;
        int bottom = screen.height - INPUT_ROW - MARGIN;
        toggle = new HubLayout.Rect(right - TOGGLE, screen.height - INPUT_ROW, TOGGLE, TOGGLE);
        int width = Math.min(MAX_WIDTH, right - MARGIN);
        int height = Math.min(MAX_HEIGHT, bottom - MARGIN);
        popup = new HubLayout.Rect(right - width, bottom - height, width, height);
        int left = popup.x() + PADDING;
        int inner = width - 2 * PADDING;
        tabs = new HubLayout.Rect(left, popup.y() + GAP, inner, TAB_HEIGHT);
        searchBar = new HubLayout.Rect(left, tabs.bottom() + GAP, inner, SEARCH_HEIGHT);
        footer = new HubLayout.Rect(popup.x() + 1, popup.bottom() - 1 - FOOTER_HEIGHT, width - 2, FOOTER_HEIGHT);
        viewport = new HubLayout.Rect(left, searchBar.bottom() + GAP, inner, Math.max(0, footer.y() - searchBar.bottom() - GAP));
        grid = new ExpressionGrid(viewport.width(), viewport.height());
        sticker = viewport.width() / (LARGE_STICKER + GAP) >= STICKER_COLUMNS ? LARGE_STICKER : SMALL_STICKER;
        font = Minecraft.getInstance().font;
        search = searchBox("");
        setEnabled(ChatConfig.discordEmotes());
    }

    private EditBox searchBox(String text) {
        EditBox box = new EditBox(font, searchBar.x() + 5, searchBar.y() + 4,
                Math.max(1, searchBar.width() - 10 - MAGNIFIER.length - GAP), 8, Component.literal("Search"));
        box.setBordered(false);
        box.setMaxLength(ExpressionCatalog.MAX_QUERY);
        box.setTextColor(MenuPainter.TEXT);
        box.setValue(text);
        box.setResponder(changed -> restart());
        return box;
    }

    static boolean isOpen() {
        return ChatConfig.discordEmotes() && current != null && current.open;
    }

    static boolean insert(EditBox input, String name) {
        if (!fits(input, name)) {
            return false;
        }
        input.insertText(insertion(input, name));
        return true;
    }

    static boolean fits(EditBox input, String name) {
        int kept = input.getValue().length() - input.getHighlighted().length();
        return kept + insertion(input, name).length() <= SharedConstants.MAX_CHAT_LENGTH;
    }

    // Asks ChatTokens about the space in front, because an emote right behind a word, colon or link stays text.
    private static String insertion(EditBox input, String name) {
        Integer highlight = ObfuscationReflectionHelper.getPrivateValue(EditBox.class, input, "highlightPos");
        int start = Math.min(input.getCursorPosition(), highlight);
        int end = Math.max(input.getCursorPosition(), highlight);
        String before = input.getValue().substring(0, start);
        String after = input.getValue().substring(end);
        boolean found = ChatTokens.emotes(before + token(name)).stream().anyMatch(emote -> emote.start() == start);
        boolean spaced = !after.isEmpty() && Character.isWhitespace(after.charAt(0));
        return (found ? "" : " ") + token(name) + (spaced ? "" : " ");
    }

    static String token(String name) {
        return ":" + name + ":";
    }

    @Nullable
    private static EmotePicker on(Screen screen) {
        return current != null && current.screen == screen ? current : null;
    }

    @Nullable
    private static EmotePicker active(Screen screen) {
        EmotePicker picker = on(screen);
        if (picker == null) {
            return null;
        }
        picker.setEnabled(ChatConfig.discordEmotes());
        return picker.enabled ? picker : null;
    }

    @SubscribeEvent
    static void onScreenInit(ScreenEvent.Init.Post event) {
        if (event.getScreen() instanceof ChatScreen screen) {
            current = event.getListenersList().stream()
                    .filter(EditBox.class::isInstance)
                    .map(EditBox.class::cast)
                    .findFirst()
                    .map(input -> new EmotePicker(screen, input))
                    .orElse(null);
        }
    }

    @SubscribeEvent
    static void onScreenClosing(ScreenEvent.Closing event) {
        if (on(event.getScreen()) != null) {
            current = null;
        }
    }

    // Chat links under the popup must not react to a cursor that is over the popup.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onScreenRendering(ScreenEvent.Render.Pre event) {
        EmotePicker picker = active(event.getScreen());
        if (picker != null && picker.open && picker.popup.contains(event.getMouseX(), event.getMouseY())) {
            event.setCanceled(true);
            event.getScreen().renderWithTooltip(event.getGuiGraphics(), Integer.MAX_VALUE, Integer.MAX_VALUE, event.getPartialTick());
        }
    }

    @SubscribeEvent
    static void onScreenRendered(ScreenEvent.Render.Post event) {
        EmotePicker picker = active(event.getScreen());
        if (picker != null) {
            picker.render(event.getGuiGraphics(), event.getMouseX(), event.getMouseY(), event.getPartialTick());
        }
    }

    @SubscribeEvent
    static void onMousePressed(ScreenEvent.MouseButtonPressed.Pre event) {
        EmotePicker picker = active(event.getScreen());
        if (picker != null && picker.mouseClicked(event.getMouseX(), event.getMouseY(), event.getButton())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void onMouseScrolled(ScreenEvent.MouseScrolled.Pre event) {
        EmotePicker picker = active(event.getScreen());
        if (picker != null && picker.open && picker.popup.contains(event.getMouseX(), event.getMouseY())) {
            picker.scrolled(event.getMouseX(), event.getMouseY(), event.getScrollDeltaY());
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void onKeyPressed(ScreenEvent.KeyPressed.Pre event) {
        EmotePicker picker = active(event.getScreen());
        if (picker != null && picker.keyPressed(event.getKeyCode(), event.getScanCode(), event.getModifiers())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void onKeyReleased(ScreenEvent.KeyReleased.Pre event) {
        EmotePicker picker = on(event.getScreen());
        if (picker != null && event.getKeyCode() == picker.closingKey) {
            picker.closingKey = NO_KEY;
        }
    }

    @SubscribeEvent
    static void onCharacterTyped(ScreenEvent.CharacterTyped.Pre event) {
        EmotePicker picker = active(event.getScreen());
        if (picker != null && picker.open) {
            picker.search.charTyped(event.getCodePoint(), event.getModifiers());
            event.setCanceled(true);
        }
    }

    // Without the button beside it, the chat input gets its full width back.
    private void setEnabled(boolean next) {
        if (next == enabled) {
            return;
        }
        enabled = next;
        if (open) {
            close();
        }
        input.setWidth(enabled ? toggle.x() - MARGIN - input.getX() : inputWidth);
    }

    // An edit box keeps the font it was made with, so another font needs another box.
    private void useFont(Font selected) {
        if (selected == font) {
            return;
        }
        font = selected;
        boolean focused = search.isFocused();
        search = searchBox(search.getValue());
        search.setFocused(focused);
    }

    private void restart() {
        pointed = null;
        grid.reset();
        refresh();
    }

    private void refresh() {
        int width = viewport.width();
        ExpressionGrid.Shape shape = switch (tab) {
            case EMOJI -> new ExpressionGrid.Shape(Math.max(1, width / EMOJI_CELL), 0, item -> EMOJI_CELL);
            case STICKERS -> new ExpressionGrid.Shape(Math.max(1, width / (sticker + GAP)), 0, item -> sticker + GAP);
            case GIFS -> new ExpressionGrid.Shape(GIF_COLUMNS, GAP, this::gifHeight);
        };
        String query = search.getValue();
        grid.show(tab.sections(query, shape.columns()), shape);
        prompt = tab.prompt(query);
    }

    // Only moving down asks for more, because searches are limited and a short page is always near its end.
    private void loadMore() {
        refresh();
        if (tab == ExpressionTab.GIFS && grid.nearEnd()) {
            ExpressionCatalog.moreGifs(search.getValue());
        }
    }

    private int gifHeight(ExpressionTab.Item gif) {
        float ratio = gifRatios.getOrDefault(gif.image(), GIF_RATIO);
        return Math.clamp(Math.round((viewport.width() - GAP) / GIF_COLUMNS * ratio), MIN_GIF_HEIGHT, MAX_GIF_HEIGHT);
    }

    private void open() {
        open = true;
        tab = ExpressionTab.EMOJI;
        search.setValue("");
        search.setFocused(true);
        // The chat input otherwise keeps its blinking cursor while the search takes the keys.
        input.setCanLoseFocus(true);
        screen.setFocused(null);
    }

    private void show(ExpressionTab next) {
        tab = next;
        restart();
    }

    private void close() {
        open = false;
        search.setFocused(false);
        screen.setFocused(input);
        input.setCanLoseFocus(false);
    }

    private boolean pick() {
        ExpressionTab.Item item = grid.selectedItem();
        if (item == null || problem(item) != null) {
            return false;
        }
        close();
        switch (item) {
            case ExpressionTab.Emoji emoji -> {
                insert(input, emoji.name());
                ExpressionFavorites.useEmoji(emoji.name());
            }
            case ExpressionTab.Sticker picked -> {
                send(picked.sticker().url());
                ExpressionFavorites.useSticker(picked.sticker().id());
            }
            case ExpressionTab.Gif picked -> send(picked.gif().url());
        }
        return true;
    }

    // Kept out of the sent messages, because a new entry there makes the up key drop the unfinished message.
    private void send(String url) {
        screen.handleChatInput(url, false);
    }

    /** Why an item cannot be picked, or null when it can. */
    @Nullable
    private String problem(ExpressionTab.Item item) {
        return switch (item) {
            case ExpressionTab.Emoji emoji -> fits(input, emoji.name()) ? null : "The message is too long";
            case ExpressionTab.Gif gif -> gif.sendable() ? null : "This GIF cannot be sent";
            // The catalog only offers stickers with a link that fits in a message of its own.
            case ExpressionTab.Sticker picked -> null;
        };
    }

    private void scrolled(double x, double y, double delta) {
        grid.scroll(-delta * SCROLL);
        point(x, y);
        if (delta < 0) {
            loadMore();
        }
    }

    private void point(double x, double y) {
        int index = indexAt(x, y);
        if (index >= 0) {
            grid.select(index);
        }
        pointed = index < 0 ? null : grid.selectedItem();
    }

    private boolean mouseClicked(double x, double y, int button) {
        if (toggle.contains(x, y)) {
            if (button == InputConstants.MOUSE_BUTTON_LEFT) {
                playClick();
                if (open) {
                    close();
                } else {
                    open();
                }
            }
            return true;
        }
        if (!open) {
            return false;
        }
        if (!popup.contains(x, y)) {
            close();
            // Only a click in the chat input also does its normal work, so dismissing never opens a link.
            return !input.isMouseOver(x, y);
        }
        ExpressionTab clicked = tabAt(x, y);
        if (clicked != null) {
            if (button == InputConstants.MOUSE_BUTTON_LEFT && clicked != tab) {
                playClick();
                show(clicked);
            }
        } else if (indexAt(x, y) < 0) {
            search.mouseClicked(x, y, button);
        } else {
            clickItem(x, y, button);
        }
        return true;
    }

    private void clickItem(double x, double y, int button) {
        ExpressionTab.Item before = (int) x == lastMouseX && (int) y == lastMouseY ? pointed : null;
        point(x, y);
        // A preview that just loaded can push another GIF under a resting cursor, which must not be sent by surprise.
        if (before != null && !before.equals(pointed)) {
            return;
        }
        if (button == InputConstants.MOUSE_BUTTON_LEFT) {
            pick();
        } else if (button == InputConstants.MOUSE_BUTTON_RIGHT && pointed instanceof ExpressionTab.Gif picked
                && (picked.keepable() || ExpressionFavorites.isFavorite(picked.gif().id()))) {
            ExpressionFavorites.toggle(picked.gif());
            refresh();
        }
    }

    private static void playClick() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1));
    }

    private boolean keyPressed(int key, int scanCode, int modifiers) {
        // Holding the key that closed the popup would otherwise send the message or leave the chat.
        if (key == closingKey) {
            return true;
        }
        if (!open) {
            return false;
        }
        if (key == InputConstants.KEY_ESCAPE) {
            close();
            closingKey = key;
        } else if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            if (pick()) {
                closingKey = key;
            }
        } else if (key == InputConstants.KEY_TAB) {
            show(tab.step((modifiers & GLFW.GLFW_MOD_SHIFT) == 0 ? 1 : -1));
        } else if (modifiers != 0 || !navigate(key)) {
            search.keyPressed(key, scanCode, modifiers);
        }
        return true;
    }

    private boolean navigate(int key) {
        switch (key) {
            case InputConstants.KEY_LEFT -> grid.move(-1);
            case InputConstants.KEY_RIGHT -> grid.move(1);
            case InputConstants.KEY_UP -> grid.moveRows(-1);
            case InputConstants.KEY_DOWN -> grid.moveRows(1);
            case InputConstants.KEY_PAGEUP -> grid.movePage(-1);
            case InputConstants.KEY_PAGEDOWN -> grid.movePage(1);
            default -> {
                return false;
            }
        }
        pointed = null;
        if (key == InputConstants.KEY_RIGHT || key == InputConstants.KEY_DOWN || key == InputConstants.KEY_PAGEDOWN) {
            loadMore();
        }
        return true;
    }

    private int indexAt(double x, double y) {
        return viewport.contains(x, y) ? grid.indexAt(x - viewport.x(), y - viewport.y()) : -1;
    }

    @Nullable
    private ExpressionTab tabAt(double x, double y) {
        for (ExpressionTab candidate : ExpressionTab.values()) {
            if (bounds(candidate).contains(x, y)) {
                return candidate;
            }
        }
        return null;
    }

    private HubLayout.Rect bounds(ExpressionTab of) {
        int count = ExpressionTab.values().length;
        int left = tabs.width() * of.ordinal() / count;
        int right = tabs.width() * (of.ordinal() + 1) / count;
        return new HubLayout.Rect(tabs.x() + left, tabs.y(), right - left, tabs.height());
    }

    private void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        drawPattern(g, SMILEY, toggle.x() + (TOGGLE - SMILEY.length) / 2, toggle.y() + (TOGGLE - SMILEY.length) / 2,
                open || toggle.contains(mouseX, mouseY) ? GOLD : MUTED);
        if (!open) {
            return;
        }
        refresh();
        followMouse(mouseX, mouseY);
        useFont(UiFonts.select(Minecraft.getInstance().font));
        g.pose().pushPose();
        g.pose().translate(0, 0, DEPTH);
        g.fill(popup.x(), popup.y(), popup.right(), popup.bottom(), ModalShell.SURFACE);
        for (ExpressionTab each : ExpressionTab.values()) {
            drawTab(g, font, each, tabAt(mouseX, mouseY) == each);
        }
        g.fill(searchBar.x(), searchBar.y(), searchBar.right(), searchBar.bottom(), MenuPainter.RAISED);
        search.setSuggestion(search.getValue().isEmpty() ? clip(font, prompt, search.getInnerWidth()) : null);
        search.render(g, mouseX, mouseY, partialTick);
        drawPattern(g, MAGNIFIER, searchBar.right() - 5 - MAGNIFIER.length, searchBar.y() + 5, MUTED);
        g.enableScissor(viewport.x(), viewport.y(), viewport.right(), viewport.bottom());
        drawGrid(g, font);
        g.disableScissor();
        HubLayout.Rect thumb = grid.thumb(popup.right() - 4, 2);
        g.fill(thumb.x(), viewport.y() + thumb.y(), thumb.right(), viewport.y() + thumb.bottom(), MenuPainter.DISABLED);
        drawFooter(g, font);
        g.renderOutline(popup.x(), popup.y(), popup.width(), popup.height(), ModalShell.BORDER);
        g.pose().popPose();
    }

    // Only a moving mouse selects, so a resting one does not undo the arrow keys.
    private void followMouse(int mouseX, int mouseY) {
        if (mouseX == lastMouseX && mouseY == lastMouseY) {
            return;
        }
        lastMouseX = mouseX;
        lastMouseY = mouseY;
        point(mouseX, mouseY);
    }

    private static void drawPattern(GuiGraphics g, String[] pattern, int left, int top, int color) {
        for (int row = 0; row < pattern.length; row++) {
            for (int column = 0; column < pattern[row].length(); column++) {
                if (pattern[row].charAt(column) == '#') {
                    g.fill(left + column, top + row, left + column + 1, top + row + 1, color);
                }
            }
        }
    }

    private void drawTab(GuiGraphics g, Font font, ExpressionTab each, boolean hovered) {
        HubLayout.Rect area = bounds(each);
        boolean active = each == tab;
        if (active) {
            g.fill(area.x(), area.y(), area.right(), area.bottom(), MenuPainter.RAISED);
            g.fill(area.x(), area.bottom() - 1, area.right(), area.bottom(), GOLD);
        }
        drawCentered(g, font, each.label, area, active || hovered ? MenuPainter.TEXT : MUTED);
    }

    private void drawGrid(GuiGraphics g, Font font) {
        List<ExpressionGrid.Cell> cells = grid.cells();
        int origin = viewport.y() - grid.scroll();
        for (ExpressionGrid.Heading heading : grid.headings()) {
            // Without any items the only thing to say is why.
            if (cells.isEmpty()) {
                drawCentered(g, font, heading.note(), viewport, MUTED);
                continue;
            }
            g.drawString(font, clip(font, heading.title(), viewport.width()), viewport.x(), origin + heading.y() + 2, MUTED, false);
            if (heading.note() != null) {
                int y = origin + heading.noteY() + 2;
                g.drawString(font, clip(font, heading.note(), viewport.width()), viewport.x(), y, MenuPainter.DISABLED, false);
            }
        }
        for (int index = 0; index < cells.size(); index++) {
            HubLayout.Rect bounds = cells.get(index).bounds();
            HubLayout.Rect area = new HubLayout.Rect(viewport.x() + bounds.x(), origin + bounds.y(), bounds.width(), bounds.height());
            if (area.bottom() > viewport.y() && area.y() < viewport.bottom()) {
                drawCell(g, font, cells.get(index).item(), area, index == grid.selected());
            }
        }
    }

    private void drawCell(GuiGraphics g, Font font, ExpressionTab.Item item, HubLayout.Rect area, boolean selected) {
        boolean gif = item instanceof ExpressionTab.Gif;
        if (selected || gif) {
            g.fill(area.x(), area.y(), area.right(), area.bottom(), MenuPainter.RAISED);
        }
        switch (item) {
            case ExpressionTab.Emoji emoji -> drawImage(g, emoji.image(), area, EMOJI);
            case ExpressionTab.Sticker picked -> drawImage(g, picked.image(), area, sticker);
            case ExpressionTab.Gif picked -> drawGif(g, font, picked, area);
        }
        if (selected) {
            g.renderOutline(area.x(), area.y(), area.width(), area.height(), GOLD);
        }
    }

    private void drawGif(GuiGraphics g, Font font, ExpressionTab.Gif item, HubLayout.Rect area) {
        ChatMedia.Frame frame = ChatMedia.get(item.image());
        if (frame != null) {
            gifRatios.put(item.image(), (float) frame.height() / frame.width());
            drawFrame(g, frame, area, area.width(), area.height());
        }
        if (!item.sendable()) {
            g.fill(area.x(), area.y(), area.right(), area.bottom(), ModalShell.DIM);
            drawCentered(g, font, "Unavailable", area, MenuPainter.TEXT);
        } else if (frame == null) {
            drawCentered(g, font, item.label(), area, MenuPainter.DISABLED);
        }
        if (ExpressionFavorites.isFavorite(item.gif().id())) {
            int size = STAR.length + 4;
            g.fill(area.right() - size - 2, area.y() + 2, area.right() - 2, area.y() + 2 + size, ModalShell.DIM);
            drawPattern(g, STAR, area.right() - size, area.y() + 4, GOLD);
        }
    }

    /** Draws an emote of the given size in the middle of a square cell, or a small block while it is loading. */
    static void drawEmote(GuiGraphics g, String name, int x, int y, int cell, int size) {
        drawImage(g, EmoteCatalog.url(name), new HubLayout.Rect(x, y, cell, cell), size);
    }

    private static void drawImage(GuiGraphics g, @Nullable String url, HubLayout.Rect area, int size) {
        ChatMedia.Frame frame = url == null ? null : ChatMedia.get(url);
        if (frame == null) {
            int block = size / 2;
            int left = area.x() + (area.width() - block) / 2;
            int top = area.y() + (area.height() - block) / 2;
            g.fill(left, top, left + block, top + block, MenuPainter.BORDER);
        } else {
            drawFrame(g, frame, area, size, size);
        }
    }

    private static void drawFrame(GuiGraphics g, ChatMedia.Frame frame, HubLayout.Rect area, int maxWidth, int maxHeight) {
        float scale = Math.min((float) maxWidth / frame.width(), (float) maxHeight / frame.height());
        int width = Math.max(1, Math.round(frame.width() * scale));
        int height = Math.max(1, Math.round(frame.height() * scale));
        frame.draw(g, area.x() + (area.width() - width) / 2, area.y() + (area.height() - height) / 2, width, height, 255);
    }

    private void drawFooter(GuiGraphics g, Font font) {
        g.fill(footer.x(), footer.y(), footer.right(), footer.bottom(), MenuPainter.RAISED);
        ExpressionTab.Item item = grid.selectedItem();
        if (item == null) {
            return;
        }
        int inset = (FOOTER_HEIGHT - PREVIEW) / 2;
        drawImage(g, item.image(), new HubLayout.Rect(footer.x() + inset, footer.y() + inset, PREVIEW, PREVIEW), PREVIEW);
        int x = footer.x() + inset + PREVIEW + PADDING;
        int width = footer.right() - PADDING - x;
        String problem = problem(item);
        g.drawString(font, clip(font, item.label(), width), x, footer.y() + 4, MenuPainter.TEXT, false);
        g.drawString(font, clip(font, problem == null ? origin(item) : problem, width), x, footer.y() + 14, problem == null ? MUTED : RED, false);
    }

    private static String origin(ExpressionTab.Item item) {
        if (item instanceof ExpressionTab.Gif picked) {
            return ExpressionFavorites.isFavorite(picked.gif().id()) ? "Right-click to unfavorite"
                    : picked.keepable() ? "Right-click to favorite" : "No preview available";
        }
        return "from " + ExpressionTab.SERVER;
    }

    private static void drawCentered(GuiGraphics g, Font font, String text, HubLayout.Rect area, int color) {
        String shown = clip(font, text, area.width() - 4);
        g.drawString(font, shown, area.x() + (area.width() - font.width(shown)) / 2, area.y() + (area.height() - 8) / 2, color, false);
    }

    private static String clip(Font font, String text, int width) {
        return font.width(text) <= width ? text : font.plainSubstrByWidth(text, Math.max(0, width - font.width("..."))) + "...";
    }
}
