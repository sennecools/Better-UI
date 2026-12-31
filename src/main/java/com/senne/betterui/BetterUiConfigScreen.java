package com.senne.betterui;

import com.mojang.blaze3d.platform.InputConstants;
import com.senne.betterui.HubLayout.Rect;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

/** The Better-UI settings, opened from the mod list or the hub; every change applies and saves at once. */
final class BetterUiConfigScreen extends Screen {
    private static final String KEY = "options.betterui.";
    private static final int GLYPH = 8;
    private static final int LINE = 9;
    private static final Style MODERN_FONT = Style.EMPTY.withFont(ResourceLocation.fromNamespaceAndPath(BetterUi.MOD_ID, "modern"));

    @Nullable
    private final Screen parent;
    private final State state;
    private final List<PictureRow> rows = new ArrayList<>();
    private ItemStack bell;
    private Layout layout;
    private List<FormattedCharSequence> note = List.of();
    private boolean usedBar;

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

        /** Whether the switch does something now. */
        boolean available(ChatConfig.Feature feature) {
            return feature.worksIn(values.uiStyle()) && (feature != ChatConfig.Feature.AUTO_UPDATE || values.updateCheck());
        }

        /** Whether the feature is on and the style lets it work. */
        boolean shows(ChatConfig.Feature feature) {
            return available(feature) && values.enabled(feature);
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

    /** A full page has headings and a card for the notifications; a narrow one is a single column without the example. */
    record Layout(ModalShell shell, boolean full, Rect styles, Rect note, Rect example, Rect list, Rect notices, Rect lower, Rect done) {
        static final int HEADING = 16;
        static final int MIN_ROW = 12;
        private static final int MAX_ROW = 31;
        /** The switches that are not about chat, below the notifications. */
        static final List<ChatConfig.Feature> LOWER =
                List.of(ChatConfig.Feature.MENU_ANIMATIONS, ChatConfig.Feature.UPDATE_CHECK, ChatConfig.Feature.AUTO_UPDATE);
        static final List<ChatConfig.Feature> LISTED =
                Arrays.stream(ChatConfig.Feature.values()).filter(feature -> !LOWER.contains(feature)).toList();
        private static final int SWITCHES = LISTED.size() + LOWER.size();
        private static final int ROWS = SWITCHES + 1;
        private static final int LARGE_WIDTH = 600;
        private static final int LARGE_HEIGHT = 300;
        private static final int FULL_WIDTH = 500;
        private static final int FULL_HEIGHT = 230;
        private static final int COLUMNS_WIDTH = 340;

        static Layout of(int screenWidth, int screenHeight) {
            ModalShell shell = ModalShell.of(screenWidth, screenHeight);
            Rect area = shell.content();
            if (area.width() < COLUMNS_WIDTH) {
                return narrow(shell, area);
            }
            return area.width() >= FULL_WIDTH && area.height() >= FULL_HEIGHT ? full(shell, area) : compact(shell, area);
        }

        private static Layout full(ModalShell shell, Rect area) {
            boolean large = area.width() >= LARGE_WIDTH && area.height() >= LARGE_HEIGHT;
            int left = (area.width() - Ui.WIDE) * (large ? 50 : 44) / 100;
            int top = area.y() + HEADING;
            Rect styles = new Rect(area.x(), top, left, large ? 53 : 40);
            Rect note = new Rect(area.x(), styles.bottom() + Ui.SMALL, left, large ? LINE : 2 * LINE);
            PageFrame frame = PageFrame.of(area);
            int exampleTop = note.bottom() + Ui.SMALL;
            Rect example = new Rect(area.x(), exampleTop, left, frame.body().bottom() - exampleTop);

            int x = area.x() + left + Ui.WIDE;
            int width = area.right() - x;
            int bottom = large ? example.bottom() : area.bottom();
            int gap = large ? Ui.NORMAL : Ui.SMALL;
            int room = bottom - top - 2 * gap;
            int row = Math.clamp((room - (large ? 60 : 40)) / SWITCHES, MIN_ROW, MAX_ROW);
            Rect list = new Rect(x, top, width, LISTED.size() * row);
            Rect notices = new Rect(x, list.bottom() + gap, width, room - SWITCHES * row);
            Rect lower = new Rect(x, notices.bottom() + gap, width, LOWER.size() * row);
            return new Layout(shell, true, styles, note, example, list, notices, lower, frame.back());
        }

        private static Layout compact(ModalShell shell, Rect area) {
            // Lower in a low window, so that every row keeps its smallest height.
            int spare = area.height() - LINE - 2 * Ui.SMALL - ROWS * MIN_ROW;
            Rect styles = new Rect(area.x(), area.y(), area.width(), Math.clamp(spare, 18, 34));
            // Without room for the note, the styles explain themselves in a tooltip.
            Rect note = spare < 18 ? new Rect(area.x(), styles.bottom(), 0, 0)
                    : new Rect(area.x(), styles.bottom() + Ui.SMALL, area.width(), LINE);
            int top = note.bottom() + Ui.SMALL;
            int right = area.width() * 3 / 5;
            PageFrame frame = PageFrame.of(area);
            Rect example = new Rect(area.x(), top, area.width() - right - Ui.NORMAL, frame.body().bottom() - top);
            return rows(shell, styles, note, example, new Rect(area.right() - right, top, right, area.bottom() - top), frame.back());
        }

        private static Layout narrow(ModalShell shell, Rect area) {
            Rect styles = new Rect(area.x(), area.y(), area.width(), 18);
            PageFrame frame = PageFrame.of(area);
            int top = styles.bottom() + Ui.SMALL;
            Rect none = new Rect(area.x(), top, 0, 0);
            return rows(shell, styles, none, none, new Rect(area.x(), top, area.width(), frame.body().bottom() - top), frame.back());
        }

        private static Layout rows(ModalShell shell, Rect styles, Rect note, Rect example, Rect area, Rect done) {
            int row = Math.clamp(area.height() / ROWS, MIN_ROW, MAX_ROW);
            Rect list = new Rect(area.x(), area.y(), area.width(), LISTED.size() * row);
            // In the lowest narrow window Notifications has no row left and sits beside Done.
            boolean aside = area.height() < ROWS * MIN_ROW;
            Rect notices = aside ? new Rect(done.right() + Ui.SMALL, done.y(), area.right() - done.right() - Ui.SMALL, done.height())
                    : new Rect(area.x(), list.bottom(), area.width(), row);
            Rect lower = new Rect(area.x(), aside ? list.bottom() : notices.bottom(), area.width(), LOWER.size() * row);
            return new Layout(shell, false, styles, note, example, list, notices, lower, done);
        }

        Rect style(UiStyle style) {
            int count = UiStyle.values().length;
            int from = (styles.width() + Ui.NORMAL) * style.ordinal() / count;
            int to = (styles.width() + Ui.NORMAL) * (style.ordinal() + 1) / count - Ui.NORMAL;
            return new Rect(styles.x() + from, styles.y(), to - from, styles.height());
        }

        Rect feature(ChatConfig.Feature feature) {
            boolean below = LOWER.contains(feature);
            Rect panel = below ? lower : list;
            List<ChatConfig.Feature> switches = below ? LOWER : LISTED;
            int height = panel.height() / switches.size();
            return new Rect(panel.x(), panel.y() + switches.indexOf(feature) * height, panel.width(), height);
        }

        /** Whether a row follows another one on the same panel. */
        boolean follows(Rect row) {
            return row.y() != list.y() && row.y() < lower.bottom() && (!full || row.y() != lower.y() && row.y() != notices.y());
        }
    }

    BetterUiConfigScreen(@Nullable Screen parent) {
        this(parent, values -> {
            ChatConfig.set(values);
            Updates.onSettingChanged();
        });
    }

    BetterUiConfigScreen(@Nullable Screen parent, Consumer<ChatConfig.Values> save) {
        super(Component.translatable(KEY + "title"));
        this.parent = parent;
        this.state = new State(values -> {
            save.accept(values);
            InlineImages.layOutAgain();
            refresh();
        }, ChatConfig.current());
    }

    /** The style also changes the font, and with it what fits. */
    private void refresh() {
        rows.forEach(PictureRow::refresh);
        note = layout.note().width() == 0 ? List.of()
                : SettingButton.font().split(description(state.values().uiStyle()), layout.note().width());
    }

    @Override
    protected void init() {
        bell = new ItemStack(Items.BELL);
        layout = Layout.of(width, height);
        rows.clear();
        for (UiStyle style : UiStyle.values()) {
            addRenderableWidget(new StyleButton(style));
        }
        for (ChatConfig.Feature feature : Layout.LISTED) {
            rows.add(addRenderableWidget(new FeatureRow(feature)));
        }
        rows.add(addRenderableWidget(new NoticesRow()));
        for (ChatConfig.Feature feature : Layout.LOWER) {
            rows.add(addRenderableWidget(new FeatureRow(feature)));
        }
        addRenderableWidget(new DoneButton(layout.done(), this::onClose));
        refresh();
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    // A paused world does not answer the pages in the bar.
    @Override
    public boolean isPauseScreen() {
        return !usedBar && (parent == null || parent.isPauseScreen());
    }

    private boolean onServer() {
        return minecraft.getConnection() != null;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (button == InputConstants.MOUSE_BUTTON_LEFT && onServer()
                && layout.shell().click(x, y, () -> minecraft.setScreen(null), () -> { })) {
            usedBar = true;
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (minecraft.level == null) {
            renderPanorama(g, partialTick);
        }
        ModalShell shell = layout.shell();
        Font font = SettingButton.font();
        if (onServer()) {
            shell.draw(g, this.font, "", mouseX, mouseY);
            Rect gear = shell.settingsArea(font::width);
            g.fill(gear.x(), gear.bottom() - 1, gear.right(), gear.bottom() + 1, UiPalette.CYAN);
        } else {
            NoticeScreen.drawFrame(g, this, shell);
        }

        Rect list = layout.list();
        if (layout.full()) {
            ShopArt.text(g, font, "Style", layout.styles().x(), layout.styles().y() - Layout.HEADING, 1.5F, UiPalette.TEXT);
            ShopArt.text(g, font, "In chat", list.x(), list.y() - Layout.HEADING, 1.5F, UiPalette.TEXT);
            Ui.card(g, list, Ui.State.PLAIN, false);
            Ui.card(g, layout.lower(), Ui.State.PLAIN, false);
            drawSaved(g, font);
        } else {
            Ui.card(g, new Rect(list.x(), list.y(), list.width(), layout.lower().bottom() - list.y()), Ui.State.PLAIN, false);
            if (layout.notices().y() >= layout.lower().bottom()) {
                Ui.card(g, layout.notices(), Ui.State.PLAIN, false);
            }
        }
        int y = layout.note().y();
        for (FormattedCharSequence line : note.subList(0, Math.min(note.size(), layout.note().height() / LINE))) {
            g.drawString(font, line, layout.note().x(), y, UiPalette.MUTED, true);
            y += LINE;
        }
        if (layout.example().width() > 0) {
            drawExample(g, font, layout.example());
        }
    }

    private void drawSaved(GuiGraphics g, Font font) {
        String saved = "Changes are saved right away";
        Rect done = layout.done();
        int x = done.right() + Ui.WIDE;
        int y = SettingButton.centered(done.y(), done.height());
        if (x + ShopArt.chipWidth(font, ShopArt.Icon.CHECK, saved) <= layout.styles().right()) {
            ShopArt.icon(g, ShopArt.Icon.CHECK, x, y + 1, 1, UiPalette.GREEN);
            ShopArt.text(g, font, saved, x + ShopArt.Icon.CHECK.width() + 3, y, 1, UiPalette.MUTED);
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        SettingButton.outlineFocused(g, getFocused());
    }

    private static void text(GuiGraphics g, Component text, int x, int y, int room, int color) {
        g.drawString(SettingButton.font(), SettingButton.fit(text, room), x, y, color, true);
    }

    private static Component label(Enum<?> setting) {
        return Component.translatable(KEY + setting.name().toLowerCase(Locale.ROOT));
    }

    private static Component description(Enum<?> setting) {
        return Component.translatable(KEY + setting.name().toLowerCase(Locale.ROOT) + ".description");
    }

    /** Someone with a skin of the game itself, so never a real player. */
    private enum Speaker {
        ARI, KAI, NOOR, STEVE;

        private final ResourceLocation skin =
                ResourceLocation.withDefaultNamespace("textures/entity/player/wide/" + name().toLowerCase(Locale.ROOT) + ".png");
        private final String label = name().charAt(0) + name().substring(1).toLowerCase(Locale.ROOT);

        void face(GuiGraphics g, int x, int y, int size) {
            g.blit(skin, x, y, size, size, 8, 8, 8, 8, 64, 64);
            g.blit(skin, x, y, size, size, 40, 8, 8, 8, 64, 64);
        }
    }

    private static final int CHAT_LINE = 14;
    private static final int CHAT_PAD = 4;
    private static final int QUOTE = 11;
    private static final int FACE = 10;
    private static final int MIN_PICTURE = 16;
    private static final int MAX_PICTURE = 62;
    private static final int PICTURE_GAP = 4;
    private static final int LOW_EXAMPLE = 130;
    private static final RankBadges.Badge VIP = badge("[VIP]");
    private static final RankBadges.Badge INSANIUM = badge("[Insanium]");

    private static RankBadges.Badge badge(String rank) {
        return RankBadges.find(Component.literal(rank), 0, rank.length()).getFirst();
    }

    /** Made-up messages, drawn with the current choices. */
    private void drawExample(GuiGraphics g, Font font, Rect area) {
        Scenery.draw(g, Scenery.Kind.OVERWORLD, area);
        boolean low = area.height() < LOW_EXAMPLE;
        int margin = low ? 3 : 6;
        Rect tag = new Rect(area.x() + margin, area.y() + margin, font.width("Example") + 12, low ? 12 : 15);
        ShopArt.panel(g, tag, MenuPainter.alpha(UiPalette.BACKDROP, 200), 0);
        ShopArt.text(g, font, "Example", tag.x() + 6, SettingButton.centered(tag.y(), tag.height()), 1, UiPalette.TEXT);

        int room = area.bottom() - tag.bottom() - 2 * margin;
        int used = 2 * CHAT_PAD + 3 * CHAT_LINE;
        if (room < used) {
            return;
        }
        boolean reply = state.shows(ChatConfig.Feature.REPLY_BANNERS) && room >= used + QUOTE;
        used += reply ? QUOTE : 0;
        boolean pictures = state.shows(ChatConfig.Feature.INLINE_IMAGES);
        boolean welcome = room >= used + 2 * CHAT_LINE + (pictures ? MIN_PICTURE : 0);
        used += welcome ? CHAT_LINE : 0;
        int picture = pictures ? Math.min(MAX_PICTURE, room - used - PICTURE_GAP) : 0;
        if (picture >= MIN_PICTURE) {
            used += picture + PICTURE_GAP;
        }
        boolean link = !pictures && room >= used + CHAT_LINE;
        used += link ? CHAT_LINE : 0;

        Rect box = new Rect(area.x() + margin, area.bottom() - margin - used, area.width() - 2 * margin, used);
        // Darker than the chat of the game, so muted text stays readable on a white cloud or the sun.
        g.fill(box.x(), box.y(), box.right(), box.bottom(), MenuPainter.alpha(UiPalette.BACKDROP, 216));
        int x = box.x() + CHAT_PAD;
        int right = box.right() - CHAT_PAD;
        int y = SettingButton.centered(box.y() + CHAT_PAD, CHAT_LINE);
        say(g, font, x, y, right, Speaker.ARI, INSANIUM, false, "My new base", "My base");
        y += CHAT_LINE;
        if (picture >= MIN_PICTURE) {
            Scenery.draw(g, Scenery.Kind.OVERWORLD, new Rect(x + CHAT_LINE, y - 2, Math.min(2 * picture, right - x - CHAT_LINE), picture));
            y += picture + PICTURE_GAP;
        } else if (link) {
            ShopArt.text(g, font, Ui.fitting(font, List.of("example.com/base.png", "base.png"), right - x), x, y, 1, UiPalette.CYAN);
            y += CHAT_LINE;
        }
        say(g, font, x, y, right, Speaker.KAI, null, true, "Nice!");
        y += CHAT_LINE;
        if (reply) {
            connector(g, x + CHAT_LINE, y);
            ShopArt.text(g, font, Ui.fitting(font, List.of("Kai: Who sells steak?", "Who sells steak?", "Steak?"), right - x - 33),
                    x + 33, y, 1, UiPalette.MUTED);
            y += QUOTE;
        }
        say(g, font, x, y, right, Speaker.STEVE, VIP, true, "I do, in my shop", "I do!");
        if (welcome) {
            say(g, font, x, y + CHAT_LINE, right, Speaker.NOOR, null, false, "Welcome back", "Hi!");
        }
    }

    /** The last text is the shortest; a badge that leaves no room for it is left out. */
    private void say(GuiGraphics g, Font font, int x, int y, int right, Speaker speaker, @Nullable RankBadges.Badge badge,
            boolean emote, String... texts) {
        String name = state.values().uiStyle() == UiStyle.VANILLA ? "<" + speaker.label + "> " : speaker.label + ": ";
        int at = x;
        if (state.shows(ChatConfig.Feature.CHAT_HEADS)) {
            speaker.face(g, at, y - 1, FACE);
            at += CHAT_LINE;
        }
        int after = font.width(name) + (emote ? FACE + 3 : 0);
        if (badge != null && state.shows(ChatConfig.Feature.RANK_BADGES)) {
            int width = RankBadges.width(badge) + 4;
            if (at + width + after + font.width(texts[texts.length - 1]) <= right) {
                draw(g, badge, at, y);
                at += width;
            }
        }
        ShopArt.text(g, font, name, at, y, 1, badge != null && state.shows(ChatConfig.Feature.RANK_BADGES) ? 0xFFC8B6FF : UiPalette.TEXT);
        String text = Ui.fitting(font, List.of(texts), right - at - after);
        at += font.width(name);
        ShopArt.text(g, font, text, at, y, 1, UiPalette.TEXT);
        at += font.width(text) + 3;
        if (emote && state.shows(ChatConfig.Feature.DISCORD_EMOTES)) {
            pixels(g, SMILE, at, y - 1, 1);
        } else if (emote && at + font.width(":smile:") <= right) {
            ShopArt.text(g, font, ":smile:", at, y, 1, UiPalette.TEXT);
        }
    }

    private static void draw(GuiGraphics g, RankBadges.Badge badge, int x, int y) {
        BadgeRenderer.draw(g, badge, x, y, 255, (text, at) -> { });
    }

    /** The line from a reply up to the message that it quotes. */
    private static void connector(GuiGraphics g, int x, int y) {
        together(g, () -> {
            g.fill(x + 3, y + 3, x + 12, y + 4, UiPalette.MUTED);
            g.fill(x + 3, y + 4, x + 4, y + 10, UiPalette.MUTED);
            g.fill(x + 14, y, x + 16, y + GLYPH, UiPalette.CYAN);
        });
    }

    private record Pixels(Rect area, int color) {
    }

    private static final List<Pixels> SMILE = art("..yyyyyy..", ".yyyyyyyy.", "yyyyyyyyyy", "yykkyykkyy", "yykkyykkyy",
            "yyyyyyyyyy", "ykwwwwwwky", "yykwwwwkyy", ".yykkkkyy.", "..yyyyyy..");
    private static final List<Pixels> UP = art("...gg...", "..gggg..", ".gggggg.", "gggggggg", "...gg...", "...gg...", "...gg...");

    private static final List<Pixels> AGAIN = art("..ggggg.g", ".gg...ggg", "gg....ggg", "g........", "........g", "ggg....gg", "ggg...gg.",
            "g.ggggg..");

    private static List<Pixels> art(String... lines) {
        Map<Character, Integer> inks = Map.of('y', 0xFFFFCC4D, 'k', 0xFF5C3A14, 'w', 0xFFFFFFFF, 'g', UiPalette.GREEN);
        List<Pixels> art = new ArrayList<>();
        for (int y = 0; y < lines.length; y++) {
            for (int x = 0; x < lines[y].length(); ) {
                char ink = lines[y].charAt(x);
                int start = x;
                while (x < lines[y].length() && lines[y].charAt(x) == ink) {
                    x++;
                }
                if (ink != '.') {
                    art.add(new Pixels(new Rect(start, y, x - start, 1), inks.get(ink)));
                }
            }
        }
        return List.copyOf(art);
    }

    private static void pixels(GuiGraphics g, List<Pixels> art, int x, int y, int scale) {
        together(g, () -> art.forEach(run -> g.fill(x + run.area().x() * scale, y + run.area().y() * scale,
                x + run.area().right() * scale, y + run.area().bottom() * scale, run.color())));
    }

    // On its own every fill is a draw call; this makes it one for the whole picture.
    @SuppressWarnings("deprecation")
    private static void together(GuiGraphics g, Runnable fills) {
        g.drawManaged(fills);
    }

    private final class StyleButton extends SettingButton {
        private static final int PREVIEW_FROM = 30;

        private final UiStyle style;

        StyleButton(UiStyle style) {
            super(layout.style(style), label(style), description(style));
            this.style = style;
            if (layout.note().height() == 0) {
                // The description is already narrated as the hint.
                setTooltip(Tooltip.create(description(style), null));
            }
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
            Ui.card(g, layout.style(style), selected ? Ui.State.CHOSEN : Ui.State.PLAIN, isHovered());
            int y = centered(getY(), getHeight());
            if (getHeight() >= PREVIEW_FROM) {
                boolean large = getHeight() > 50;
                int pad = large ? 6 : 3;
                y = getBottom() - (large ? 15 : 11);
                drawPreview(g, new Rect(getX() + pad, getY() + pad, getWidth() - 2 * pad, y - (large ? 8 : 4) - getY() - pad));
            }
            Font font = font();
            int check = ShopArt.Icon.CHECK.width() + 4;
            int width = font.width(getMessage());
            boolean checked = selected && width + check <= getWidth() - 4;
            int x = getX() + Math.max(2, (getWidth() - width + (checked ? check : 0)) / 2);
            if (checked) {
                ShopArt.icon(g, ShopArt.Icon.CHECK, x - check, y + 1, 1, UiPalette.CYAN);
            }
            text(g, getMessage(), x, y, getWidth() - 4, selected ? UiPalette.CYAN : UiPalette.TEXT);
        }

        /** A message in this style, whatever the current one is. */
        private void drawPreview(GuiGraphics g, Rect area) {
            g.fill(area.x(), area.y(), area.right(), area.bottom(), 0x96000000);
            boolean vanilla = style == UiStyle.VANILLA;
            int head = vanilla ? 0 : FACE + 4;
            Font font = BetterUiConfigScreen.this.font;
            Component message = Component.empty();
            for (String text : List.of(vanilla ? "<Steve> Hi!" : "Steve: Hi!", "Hi!")) {
                message = Component.literal(text).withStyle(style == UiStyle.MODERN ? MODERN_FONT : Style.EMPTY);
                if (head + font.width(message) <= area.width() - 6) {
                    break;
                }
            }
            int x = area.x() + (area.width() - head - font.width(message)) / 2;
            int y = centered(area.y(), area.height());
            if (!vanilla) {
                Speaker.STEVE.face(g, x, y - 1, FACE);
            }
            g.drawString(font, message, x + head, y, UiPalette.TEXT, true);
        }
    }

    /** A picture, a name and, when it fits, what it does; otherwise that is a tooltip. */
    private abstract class PictureRow extends SettingButton {
        static final int PICTURE_WIDTH = 38;
        static final int PICTURE_HEIGHT = 24;
        private static final int WIDE = 280;

        private final Component explanation;
        private boolean described;

        PictureRow(Rect area, Component name, Component explanation) {
            super(area, name, explanation);
            this.explanation = explanation;
        }

        abstract void drawPicture(GuiGraphics g);

        /** Where the part on the right starts. */
        abstract int end();

        void refresh() {
            described = getHeight() >= DESCRIBED_HEIGHT && font().width(explanation) <= room();
            // The description is already narrated as the hint.
            setTooltip(described ? null : Tooltip.create(explanation, null));
        }

        private boolean small() {
            return getHeight() < DESCRIBED_HEIGHT || getWidth() < WIDE;
        }

        private int left() {
            return getX() + (small() ? 5 + PICTURE_WIDTH / 2 + 5 : 9 + PICTURE_WIDTH + 10);
        }

        private int room() {
            return end() - 5 - left();
        }

        void drawRow(GuiGraphics g) {
            if (active && isHovered()) {
                ShopArt.panel(g, new Rect(getX(), getY(), getWidth(), getHeight()), UiPalette.HOVER, 0);
            }
            if (layout.follows(new Rect(getX(), getY(), getWidth(), getHeight()))) {
                g.fill(getX() + 5, getY(), getRight() - 5, getY() + 1, UiPalette.BORDER);
            }
            float scale = small() ? 0.5F : 1;
            g.pose().pushPose();
            g.pose().translate(getX() + (small() ? 5 : 9), getY() + (getHeight() - PICTURE_HEIGHT * scale) / 2, 0);
            g.pose().scale(scale, scale, 1);
            drawPicture(g);
            g.pose().popPose();

            int top = described ? getY() + (getHeight() - 2 * GLYPH - 3) / 2 : centered(getY(), getHeight());
            text(g, getMessage(), left(), top, room(), nameColor());
            if (described) {
                text(g, explanation, left(), top + GLYPH + 3, room(), active ? UiPalette.MUTED : UiPalette.DISABLED);
            }
        }

        int nameColor() {
            return UiPalette.TEXT;
        }
    }

    private final class FeatureRow extends PictureRow {
        private final ChatConfig.Feature feature;

        FeatureRow(ChatConfig.Feature feature) {
            super(layout.feature(feature), label(feature), description(feature));
            this.feature = feature;
        }

        @Override
        void refresh() {
            active = state.available(feature);
            super.refresh();
        }

        @Override
        public void onPress() {
            state.toggle(feature);
        }

        @Override
        Component narratedState() {
            return CommonComponents.optionStatus(getMessage(), state.shows(feature));
        }

        @Override
        int nameColor() {
            return !active ? UiPalette.DISABLED : state.shows(feature) ? UiPalette.TEXT : UiPalette.MUTED;
        }

        @Override
        int end() {
            return getRight() - (layout.full() ? Ui.NORMAL : Ui.SMALL) - Ui.SWITCH_WIDTH;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            drawRow(g);
            // Half a pixel goes to the line above the row.
            int y = getY() + (getHeight() - Ui.SWITCH_HEIGHT + 1) / 2;
            Ui.toggle(g, new Rect(end(), y, Ui.SWITCH_WIDTH, Ui.SWITCH_HEIGHT), state.shows(feature), active, isHovered());
        }

        @Override
        void drawPicture(GuiGraphics g) {
            switch (feature) {
                case CHAT_HEADS -> {
                    Speaker.ARI.face(g, 3, 3, 18);
                    Speaker.STEVE.face(g, 18, 5, 18);
                }
                case RANK_BADGES -> draw(g, VIP, (PICTURE_WIDTH - RankBadges.width(VIP)) / 2, 8);
                case DISCORD_EMOTES -> pixels(g, SMILE, 9, 2, 2);
                case INLINE_IMAGES -> Scenery.draw(g, Scenery.Kind.OVERWORLD, new Rect(1, 1, 36, 22));
                case CHAT_ANIMATIONS -> together(g, () -> {
                    g.fill(1, 5, 25, 8, MenuPainter.alpha(UiPalette.CYAN, 60));
                    g.fill(7, 11, 31, 14, MenuPainter.alpha(UiPalette.CYAN, 120));
                    g.fill(13, 17, 37, 20, UiPalette.CYAN);
                });
                case REPLY_BANNERS -> together(g, () -> {
                    g.fill(4, 6, 12, 7, UiPalette.MUTED);
                    g.fill(4, 7, 5, 14, UiPalette.MUTED);
                    g.fill(14, 3, 16, 10, UiPalette.CYAN);
                    g.fill(19, 5, 35, 8, UiPalette.MUTED);
                    g.fill(4, 16, 35, 19, UiPalette.TEXT);
                });
                case MENU_ANIMATIONS -> together(g, () -> {
                    g.fill(2, 11, 12, 21, MenuPainter.alpha(UiPalette.CYAN, 60));
                    g.fill(14, 7, 24, 17, MenuPainter.alpha(UiPalette.CYAN, 120));
                    g.fill(26, 3, 36, 13, UiPalette.CYAN);
                });
                case UPDATE_CHECK -> pixels(g, UP, 11, 5, 2);
                case AUTO_UPDATE -> pixels(g, AGAIN, 10, 4, 2);
            }
        }
    }

    /** A card on a full page and a row like the others elsewhere. */
    private final class NoticesRow extends PictureRow {
        private static final int ARROW = 14;

        NoticesRow() {
            super(layout.notices(), Component.translatable(KEY + "notices"), Component.translatable(KEY + "notices.description"));
        }

        @Override
        void refresh() {
            super.refresh();
            if (layout.full()) {
                setTooltip(null);
            }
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
        int end() {
            return getRight() - 5 - ARROW;
        }

        @Override
        void drawPicture(GuiGraphics g) {
            ShopArt.item(g, font(), bell, 7, 0, 1.5F, 0, 0);
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            if (layout.full()) {
                drawCard(g);
            } else {
                drawRow(g);
            }
            int size = layout.full() ? ARROW : ShopArt.Icon.RIGHT.width();
            int x = getRight() - (layout.full() ? 10 : 8) - size;
            CounterArt.arrow(g, new Rect(x, getY() + (getHeight() - size) / 2, size, size), UiPalette.CYAN, false);
        }

        private void drawCard(GuiGraphics g) {
            Ui.card(g, layout.notices(), Ui.State.PLAIN, isHovered());
            int middle = getY() + getHeight() / 2;
            int scale = getHeight() >= 54 ? 3 : 2;
            ShopArt.glow(g, getX() + 33, middle, getHeight() / 2 - 1, UiPalette.GOLD);
            ShopArt.item(g, font(), bell, getX() + 33 - 8 * scale, middle - 8 * scale, scale, 0, 0);
            int x = getX() + 64;
            int room = getRight() - 14 - ARROW - x;
            String name = getMessage().getString();
            float size = Math.max(1, Ui.Type.TITLE.in(font(), name, room));
            int top = middle - Math.round(GLYPH * size + 4 + GLYPH) / 2;
            ShopArt.text(g, font(), name, x, top, size, UiPalette.TEXT);
            text(g, Component.translatable(KEY + "notices.description"), x, top + Math.round(GLYPH * size) + 4, room, UiPalette.MUTED);
        }
    }

    /** The way back of a settings page, at the place of Back. */
    static final class DoneButton extends SettingButton {
        private final Runnable close;

        DoneButton(Rect area, Runnable close) {
            super(area, CommonComponents.GUI_DONE, CommonComponents.EMPTY);
            this.close = close;
        }

        @Override
        public void onPress() {
            close.run();
        }

        @Override
        Component narratedState() {
            return getMessage();
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            Ui.back(g, font(), new Rect(getX(), getY(), getWidth(), getHeight()), getMessage().getString(), isHovered());
        }
    }
}
