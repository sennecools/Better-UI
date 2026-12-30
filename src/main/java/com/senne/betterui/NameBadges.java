package com.senne.betterui;

import com.google.common.collect.MapMaker;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.FormattedCharSink;
import net.minecraft.util.Mth;
import net.minecraft.util.StringDecomposer;
import net.minecraft.world.scores.PlayerTeam;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/** Measures and draws a player name with its rank labels as badges, in the tab list and above the player. */
public final class NameBadges {
    // A letter, because the bidirectional algorithm has to treat a badge like the Latin label it stands for.
    private static final String PLACEHOLDER = "A";
    private static final int GAP = 3;
    private static final int NAME_TAG_GAP = 2;
    // The disc of an icon; like a rank badge it casts its shadow past its width.
    private static final int ICON_WIDTH = CosmeticBadges.SIZE - 1;
    private static final String ELLIPSIS = "...";
    // Four and a half blocks, enough for a rank, an earned badge and most titles in front of a name of average length.
    private static final int NAME_TAG_ROOM = 180;
    // Weak keys are compared by identity, unlike entities, which are equal when their ids are.
    private static final Map<AbstractClientPlayer, NameTag> NAME_TAGS = new MapMaker().weakKeys().makeMap();
    @Nullable
    private static Split last;

    /** The equipped badge cosmetic in the tint that its glyph has. */
    private record Icon(int codePoint, int rgb) {
    }

    /** Either text, a badge or an icon, with the pixels to leave free in front of it. */
    private record Piece(@Nullable FormattedCharSequence text, @Nullable RankBadges.Badge badge, @Nullable Icon icon, int gap) {
    }

    /** What takes the place of a range of the name. */
    private record Mark(int start, int end, @Nullable RankBadges.Badge badge, @Nullable Icon icon) {
    }

    /** The pieces of a name in visual order, which like vanilla's own visual order only depend on the language. */
    private record Split(Component name, Language language, boolean gui, List<Piece> pieces) {
    }

    /** What a name that is too wide loses, from first to last; the player's own name is only shortened. */
    private enum Keep {
        TITLE, TEXT, RANK, NAME
    }

    /** A label with the whitespace behind it, or a stretch of text. */
    private record Part(List<TabPlaytime.Cell> cells, Keep keep, int width) {
    }

    @FunctionalInterface
    private interface Placer {
        void place(Piece piece, int x);
    }

    private NameBadges() {
    }

    public static int width(Font original, Component name) {
        return width(original, name, true);
    }

    /** The width above a player, where the badge cosmetic stays the glyph of the font. */
    public static int worldWidth(Font original, Component name) {
        return width(original, name, false);
    }

    private static int width(Font original, Component name, boolean gui) {
        Font font = UiFonts.select(original);
        List<Piece> pieces = pieces(name, gui);
        return pieces.isEmpty() ? font.width(name) : Mth.ceil(place(font.getSplitter(), pieces, (piece, x) -> {
        }));
    }

    /** The name to draw above a player: that of vanilla, with the title, earned badge and name gradient that the tab list shows. */
    public static Component nameTag(Font font, AbstractClientPlayer player, Component name) {
        NameTag tag = NAME_TAGS.computeIfAbsent(player, key -> new NameTag());
        if (tag.tick != player.tickCount) {
            tag.tick = player.tickCount;
            tag.follow(tabLine(player));
        }
        return tag.show(font, name, player.getGameProfile().getName(), player.getTeam());
    }

    /** What the tab list shows for a player that is really in the world, so not for the stand-ins that other mods draw. */
    private static @Nullable Component tabLine(AbstractClientPlayer player) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection == null || player.level().getEntity(player.getId()) != player) {
            return null;
        }
        PlayerInfo listed = connection.getPlayerInfo(player.getUUID());
        return listed != null && listed.getProfile().getName().equals(player.getGameProfile().getName())
                ? listed.getTabListDisplayName() : null;
    }

    /** The name itself when it fits in {@code room} pixels, or else as much of it as does. */
    public static Component fit(Font original, Component name, String player, int room) {
        if (width(original, name) <= Math.max(0, room)) {
            return name;
        }
        StringSplitter splitter = UiFonts.select(original).getSplitter();
        List<Part> parts = new Dissector(splitter, TabPlaytime.cells(ranked(name))).parts(player);
        int width = parts.stream().mapToInt(Part::width).sum();
        for (Part part : parts.stream().sorted(Comparator.comparing(Part::keep)).toList()) {
            if (width <= room || part.keep == Keep.NAME) {
                break;
            }
            parts.remove(part);
            width -= part.width;
        }
        List<TabPlaytime.Cell> kept = parts.stream().flatMap(part -> part.cells.stream()).toList();
        return TabPlaytime.join(width <= room ? kept : shorten(splitter, kept, room));
    }

    /** Ends the text in an ellipsis with the style of the letter in front of it, or in a letter when there is no room for both. */
    private static List<TabPlaytime.Cell> shorten(StringSplitter splitter, List<TabPlaytime.Cell> cells, int room) {
        float end = 0;
        int whole = 0;
        int letters = 0;
        int withEllipsis = 0;
        for (int index = 0; index < cells.size(); index++) {
            TabPlaytime.Cell cell = cells.get(index);
            end += splitter.stringWidth(FormattedText.of(Character.toString(cell.codePoint()), cell.style()));
            if (Character.isWhitespace(cell.codePoint())) {
                continue;
            }
            letters = index + 1;
            whole = end <= room ? letters : whole;
            withEllipsis = end + splitter.stringWidth(FormattedText.of(ELLIPSIS, cell.style())) <= room ? letters : withEllipsis;
        }
        if (whole == letters || withEllipsis == 0) {
            return cells.subList(0, whole);
        }
        List<TabPlaytime.Cell> shortened = new ArrayList<>(cells.subList(0, withEllipsis));
        TabPlaytime.Cell last = shortened.getLast();
        ELLIPSIS.codePoints().forEach(dot -> shortened.add(new TabPlaytime.Cell(dot, last.style(), last.offset())));
        return shortened;
    }

    /** Whether the name is drawn here with badges or icons, so its width differs from that of the font. */
    static boolean badged(Component name) {
        return !pieces(name, true).isEmpty();
    }

    /** Draws the name like {@link GuiGraphics#drawString}, or returns false when it has no badges and no gradient. */
    public static boolean draw(GuiGraphics g, Font original, Component name, int x, int y, int color) {
        List<Piece> pieces = pieces(name, true);
        int visible = visible(color);
        if (pieces.isEmpty()) {
            FormattedCharSequence text = name.getVisualOrderText();
            if (!NameGlint.gradient(letters(text, nameStart(text), Integer.MAX_VALUE))) {
                return false;
            }
            g.drawString(original, text, x, y, color);
            glint(g, original, text, x, y, visible >>> 24);
            return true;
        }
        Font font = UiFonts.select(original);
        ChatLine.TextDrawer drawer = (text, textX) -> g.drawString(font, text, textX, y, visible);
        place(font.getSplitter(), pieces, (piece, at) -> {
            if (piece.badge != null) {
                BadgeRenderer.draw(g, piece.badge, x + at, y, visible >>> 24, drawer);
            } else if (piece.icon != null) {
                CosmeticBadges.draw(g, piece.icon.codePoint, piece.icon.rgb, x + at, y, visible >>> 24);
            } else {
                drawer.draw(piece.text, x + at);
                if (piece == pieces.getLast()) {
                    glint(g, font, piece.text, x + at, y, visible >>> 24);
                }
            }
        });
        return true;
    }

    private static void glint(GuiGraphics g, Font font, FormattedCharSequence text, int x, int y, int alpha) {
        int start = nameStart(text);
        float before = font.getSplitter().stringWidth(letters(text, 0, start));
        NameGlint.draw(g, font, letters(text, start, Integer.MAX_VALUE), x + before, y, alpha);
    }

    // The name follows the last uncolored space, the one Better-TabList puts behind its labels.
    private static int nameStart(FormattedCharSequence text) {
        int[] seen = new int[2];
        text.accept((index, style, codePoint) -> {
            seen[0]++;
            if (Character.isWhitespace(codePoint) && style.getColor() == null) {
                seen[1] = seen[0];
            }
            return true;
        });
        return seen[1];
    }

    // Counts letters, because a composed sequence does not number them.
    private static FormattedCharSequence letters(FormattedCharSequence text, int from, int to) {
        return sink -> {
            int[] at = {0};
            return text.accept((index, style, codePoint) -> {
                int letter = at[0]++;
                return letter < from || letter >= to || sink.accept(index, style, codePoint);
            });
        };
    }

    /** Draws the name like {@link Font#drawInBatch} without a shadow, or returns false when it has no badges. */
    public static boolean drawInWorld(Font original, Component name, float x, float y, int color, Matrix4f pose,
            MultiBufferSource buffers, Font.DisplayMode mode, int background, int light) {
        List<Piece> pieces = pieces(name, false);
        if (pieces.isEmpty()) {
            return false;
        }
        Font font = UiFonts.select(original);
        int visible = visible(color);
        float width = place(font.getSplitter(), pieces, (piece, at) -> {
            if (piece.badge == null) {
                font.drawInBatch(piece.text, x + at, y, visible, false, pose, buffers, mode, 0, light);
            } else {
                BadgeRenderer.drawInWorld(piece.badge, x + at, y, visible, pose, buffers, mode, light);
            }
        });
        if (background != 0) {
            // Last like in vanilla, because it lies in front of the text. An empty text has a background from -1 to 1.
            Matrix4f stretched = new Matrix4f(pose).translate(x + width / 2, 0, 0).scale(width / 2 + 1, 1, 1);
            font.drawInBatch(FormattedCharSequence.EMPTY, 0, y, visible, false, stretched, buffers, mode, background, light);
        }
        return true;
    }

    // The same as Font.adjustColor, which is private.
    private static int visible(int color) {
        return (color & 0xFC000000) == 0 ? color | 0xFF000000 : color;
    }

    /** Puts the pieces next to each other, each on a whole pixel, and returns where the last one ends. */
    private static float place(StringSplitter splitter, List<Piece> pieces, Placer placer) {
        float end = 0;
        for (Piece piece : pieces) {
            int x = Mth.ceil(end) + piece.gap;
            placer.place(piece, x);
            end = x + (piece.badge != null ? RankBadges.width(piece.badge)
                    : piece.icon != null ? ICON_WIDTH : splitter.stringWidth(piece.text));
        }
        return end;
    }

    /** The pieces of the name, or none when it has no badges. */
    private static List<Piece> pieces(Component name, boolean gui) {
        if (!ChatConfig.rankBadges()) {
            return List.of();
        }
        // Vanilla measures and draws the same name several times in a row.
        Language language = Language.getInstance();
        Split split = last;
        if (split == null || split.name != name || split.language != language || split.gui != gui) {
            split = new Split(name, language, gui, split(name, language, gui));
            last = split;
        }
        return split.pieces;
    }

    private static List<Piece> split(Component name, Language language, boolean gui) {
        if (gui) {
            name = ranked(name);
        }
        List<Mark> marks = new ArrayList<>();
        for (RankBadges.Badge badge : RankBadges.find(name, 0, name.getString().length())) {
            marks.add(new Mark(badge.start(), badge.end(), badge, null));
        }
        if (gui) {
            List<TabPlaytime.Cell> cells = TabPlaytime.cells(name);
            int index = cosmetic(cells);
            if (index >= 0) {
                TabPlaytime.Cell cell = cells.get(index);
                marks.add(new Mark(cell.offset(), cell.offset() + Character.charCount(cell.codePoint()), null,
                        new Icon(cell.codePoint(), cell.style().getColor().getValue())));
                marks.sort(Comparator.comparingInt(Mark::start));
            }
        }
        if (marks.isEmpty()) {
            return List.of();
        }
        Marker marker = new Marker(marks);
        name.visit(marker, Style.EMPTY);
        Collector collector = new Collector(marker.marks, gui ? GAP : NAME_TAG_GAP);
        language.getVisualOrder(FormattedText.composite(marker.characters)).accept(collector);
        collector.addText();
        return collector.pieces;
    }

    /** The name with a badge cosmetic in front of its labels moved behind the rank and given an uncolored space. */
    private static Component ranked(Component name) {
        if (!ChatConfig.rankBadges()) {
            return name;
        }
        List<TabPlaytime.Cell> cells = TabPlaytime.cells(name);
        int glyph = 0;
        while (glyph < cells.size() && !glyph(cells, glyph)) {
            glyph++;
        }
        if (glyph == cells.size()) {
            return name;
        }
        Component joined = TabPlaytime.join(cells);
        String line = joined.getString();
        int next = skipSpaces(line, line.offsetByCodePoints(0, glyph + 1));
        boolean changed = false;
        for (RankBadges.Badge badge : RankBadges.find(joined, next, line.length())) {
            // A server logo is not a label of the player.
            if (badge.start() != next || badge.icon() != null) {
                break;
            }
            TabPlaytime.Cell space = cells.get(glyph + 1);
            if (space.style().getColor() != null) {
                Style plain = space.style().withColor((TextColor) null);
                cells.set(glyph + 1, new TabPlaytime.Cell(space.codePoint(), plain, space.offset()));
                changed = true;
            }
            next = skipSpaces(line, badge.end());
            if (!badge.title()) {
                int start = line.codePointCount(0, badge.start());
                int end = line.codePointCount(0, next);
                Collections.rotate(cells.subList(glyph, end), end - start);
                changed = true;
                break;
            }
        }
        return changed ? TabPlaytime.join(cells) : name;
    }

    private static int skipSpaces(String line, int from) {
        while (from < line.length() && Character.isWhitespace(line.charAt(from))) {
            from++;
        }
        return from;
    }

    /** The cell of the equipped badge cosmetic, which has the uncolored space of Better-TabList behind it, or -1. */
    private static int cosmetic(List<TabPlaytime.Cell> cells) {
        for (int index = 0; index < cells.size(); index++) {
            if (glyph(cells, index) && cells.get(index + 1).style().getColor() == null) {
                return index;
            }
        }
        return -1;
    }

    /** Whether the cell is a colored badge glyph that stands as a word of its own. */
    private static boolean glyph(List<TabPlaytime.Cell> cells, int index) {
        TabPlaytime.Cell glyph = cells.get(index);
        return index + 1 < cells.size() && CosmeticBadges.known(glyph.codePoint()) && glyph.style().getColor() != null
                && (index == 0 || Character.isWhitespace(cells.get(index - 1).codePoint()))
                && Character.isWhitespace(cells.get(index + 1).codePoint());
    }

    /** The name above one player, which is only made again when vanilla's name, the tab list line or the settings change. */
    static final class NameTag {
        private int tick = -1;
        private @Nullable Component line;
        private Component vanilla;
        private ChatConfig.Values config;
        private @Nullable Split shown;

        void follow(@Nullable Component current) {
            if (line != current) {
                line = current;
                shown = null;
            }
        }

        Component show(Font font, Component name, String player, @Nullable PlayerTeam team) {
            Language language = Language.getInstance();
            if (shown == null || shown.language != language || config != ChatConfig.current() || !name.equals(vanilla)) {
                vanilla = name;
                config = ChatConfig.current();
                Component decorated = line == null || !isVanilla(name, player, team) ? name
                        : Cosmetics.of(line, player).addTo(font, name, team == null ? 0 : TabPlaytime.cells(team.getPlayerPrefix()).size());
                shown = new Split(decorated, language, false, split(decorated, language, false));
            }
            last = shown;
            return shown.name;
        }

        /** Whether the name is what vanilla makes of the player and the team, without anything from another mod. */
        private static boolean isVanilla(Component name, String player, @Nullable PlayerTeam team) {
            Style events = name.getStyle();
            return Component.literal("").append(PlayerTeam.formatNameForTeam(team, Component.literal(player)))
                    .withStyle(style -> style.withInsertion(events.getInsertion()).withClickEvent(events.getClickEvent())
                            .withHoverEvent(events.getHoverEvent()))
                    .equals(name);
        }
    }

    /** What a tab list line adds to the plain name of a player; all of it is empty when that name is not surely the end of the line. */
    private record Cosmetics(List<TabPlaytime.Cell> badge, List<TabPlaytime.Cell> title, List<TextColor> gradient) {
        private static final Cosmetics NONE = new Cosmetics(List.of(), List.of(), List.of());

        private static Cosmetics of(Component line, String player) {
            TabPlaytime playtime = TabPlaytime.of(line);
            List<TabPlaytime.Cell> cells = TabPlaytime.cells(playtime == null ? line : playtime.name());
            Component text = TabPlaytime.join(cells);
            String shown = text.getString();
            if (!shown.endsWith(player)) {
                return NONE;
            }
            int nameStart = shown.length() - player.length();
            String front = shown.substring(0, nameStart).stripTrailing();
            int name = cells.size() - player.length();
            boolean labelled = behindLabel(cells, name);
            // Any other word there can be a part of a nickname.
            if (!labelled && !front.isEmpty() && !front.endsWith("]")) {
                return NONE;
            }
            List<RankBadges.Badge> labels = RankBadges.find(text, 0, nameStart);
            boolean titled = labelled && !labels.isEmpty() && labels.getLast().title() && labels.getLast().end() == front.length();
            int title = name;
            if (titled) {
                title = shown.codePointCount(0, labels.getLast().start());
            } else if (labelled && earnedBadge(cells, name) == name) {
                title = otherLabel(cells, name);
            }
            int badge = earnedBadge(cells, title);
            List<TextColor> colors = cells.subList(name, cells.size()).stream().map(cell -> cell.style().getColor()).toList();
            boolean gradient = colors.stream().allMatch(Objects::nonNull) && colors.stream().distinct().count() > 1;
            return new Cosmetics(cells.subList(badge, title), titled ? cells.subList(title, name) : List.of(), gradient ? colors : List.of());
        }

        /** Whether a colored label ends in front of {@code end} with the uncolored space of Better-TabList, which no nickname has inside it. */
        private static boolean behindLabel(List<TabPlaytime.Cell> cells, int end) {
            return end > 1 && Character.isWhitespace(cells.get(end - 1).codePoint()) && !colored(cells, end - 1) && colored(cells, end - 2);
        }

        private static boolean colored(List<TabPlaytime.Cell> cells, int index) {
            return cells.get(index).style().getColor() != null;
        }

        /** Where the symbol in front of {@code end} starts, or {@code end} without one. */
        private static int earnedBadge(List<TabPlaytime.Cell> cells, int end) {
            return behindLabel(cells, end) && Character.getType(cells.get(end - 2).codePoint()) == Character.OTHER_SYMBOL ? end - 2 : end;
        }

        /** Where the colored text in front of {@code end} starts, which can be a shortened or unknown title, so it is never shown. */
        private static int otherLabel(List<TabPlaytime.Cell> cells, int end) {
            int start = end - 1;
            while (start > 0 && colored(cells, start - 1)) {
                start--;
            }
            return start;
        }

        /** Adds everything to vanilla's name, in which the player's own name starts at {@code start}, but no title that makes it too wide. */
        private Component addTo(Font font, Component name, int start) {
            if (badge.isEmpty() && title.isEmpty() && gradient.isEmpty()) {
                return name;
            }
            List<TabPlaytime.Cell> cells = TabPlaytime.cells(name);
            for (int index = 0; index < gradient.size(); index++) {
                TabPlaytime.Cell letter = cells.get(start + index);
                Style colored = letter.style().withColor(gradient.get(index));
                cells.set(start + index, new TabPlaytime.Cell(letter.codePoint(), colored, letter.offset()));
            }
            cells.addAll(start, badge);
            Component untitled = TabPlaytime.join(cells);
            cells.addAll(start + badge.size(), title);
            Component titled = TabPlaytime.join(cells);
            return worldWidth(font, titled) <= NAME_TAG_ROOM ? titled : untitled;
        }
    }

    /** Takes a line apart into its labels, the name of the player and the other text around them. */
    private static final class Dissector {
        private final StringSplitter splitter;
        private final List<TabPlaytime.Cell> cells;
        // Without legacy color codes, so every cell is one code point of it.
        private final Component text;
        private final String line;
        private final List<Part> parts = new ArrayList<>();

        private Dissector(StringSplitter splitter, List<TabPlaytime.Cell> cells) {
            this.splitter = splitter;
            this.cells = cells;
            text = TabPlaytime.join(cells);
            line = text.getString();
        }

        private List<Part> parts(String player) {
            int name = nameStart(player);
            int end = 0;
            for (RankBadges.Badge badge : RankBadges.find(text, 0, line.length())) {
                addText(end, badge.start(), name);
                end = badge.end();
                while (end < line.length() && Character.isWhitespace(line.charAt(end))) {
                    end++;
                }
                add(badge.start(), end, badge.title() ? Keep.TITLE : Keep.RANK, badge);
            }
            addText(end, line.length(), name);
            List<Keep> keeps = parts.stream().map(Part::keep).toList();
            if (!keeps.contains(Keep.NAME)) {
                // A nickname, which the server puts behind the labels.
                int last = keeps.contains(Keep.TEXT) ? keeps.lastIndexOf(Keep.TEXT) : keeps.size() - 1;
                parts.set(last, new Part(parts.get(last).cells, Keep.NAME, parts.get(last).width));
            }
            return parts;
        }

        /** Where the name of the player starts as a word of its own, or -1. */
        private int nameStart(String player) {
            int start = line.lastIndexOf(player);
            while (start > 0 && (Character.isLetterOrDigit(line.charAt(start - 1)) || line.charAt(start - 1) == '_')) {
                start = line.lastIndexOf(player, start - 1);
            }
            return start;
        }

        private void addText(int from, int to, int name) {
            int index = ChatConfig.rankBadges() ? cosmetic(cells) : -1;
            int icon = index < 0 ? -1 : line.offsetByCodePoints(0, index);
            if (icon < from || icon >= to) {
                addWords(from, to, name);
                return;
            }
            int end = icon + Character.charCount(cells.get(index).codePoint());
            while (end < to && Character.isWhitespace(line.charAt(end))) {
                end++;
            }
            addWords(from, icon, name);
            parts.add(new Part(cells(icon, end), Keep.TEXT, ICON_WIDTH + GAP));
            addWords(end, to, name);
        }

        private void addWords(int from, int to, int name) {
            boolean named = from <= name && name < to;
            add(from, named ? name : to, Keep.TEXT, null);
            if (named) {
                add(name, to, Keep.NAME, null);
            }
        }

        private void add(int from, int to, Keep keep, @Nullable RankBadges.Badge badge) {
            if (from == to) {
                return;
            }
            List<TabPlaytime.Cell> part = cells(from, to);
            boolean drawn = badge != null && ChatConfig.rankBadges();
            parts.add(new Part(part, keep, drawn ? RankBadges.width(badge) + GAP
                    : Mth.ceil(splitter.stringWidth(TabPlaytime.join(part)))));
        }

        private List<TabPlaytime.Cell> cells(int from, int to) {
            return cells.subList(line.codePointCount(0, from), line.codePointCount(0, to));
        }
    }

    /** Collects the pieces in visual order, with a fixed gap behind every badge and icon in place of any whitespace there. */
    private static final class Collector implements FormattedCharSink {
        private final Map<String, Mark> marks;
        private final int gap;
        private final List<Piece> pieces = new ArrayList<>();
        private final List<FormattedCharSequence> run = new ArrayList<>();

        private Collector(Map<String, Mark> marks, int gap) {
            this.marks = marks;
            this.gap = gap;
        }

        @Override
        public boolean accept(int index, Style style, int codePoint) {
            Mark mark = marks.get(style.getInsertion());
            if (mark != null) {
                addText();
                add(null, mark.badge, mark.icon);
            } else if (!run.isEmpty() || pieces.isEmpty() || !Character.isWhitespace(codePoint)) {
                run.add(FormattedCharSequence.codepoint(codePoint, style));
            }
            return true;
        }

        private void addText() {
            if (!run.isEmpty()) {
                add(FormattedCharSequence.composite(List.copyOf(run)), null, null);
                run.clear();
            }
        }

        private void add(@Nullable FormattedCharSequence text, @Nullable RankBadges.Badge badge, @Nullable Icon icon) {
            boolean behindMark = !pieces.isEmpty() && pieces.getLast().text == null;
            pieces.add(new Piece(text, badge, icon, behindMark ? gap : 0));
        }
    }

    // Resolves legacy color codes first, so text after a badge keeps the color that was set in front of it.
    private static final class Marker implements FormattedText.StyledContentConsumer<Void> {
        private final List<Mark> found;
        // Looked up by identity, so an insertion from the server is never taken for a badge.
        private final Map<String, Mark> marks = new IdentityHashMap<>();
        private final List<FormattedText> characters = new ArrayList<>();
        private int offset;
        private int markEnd;

        private Marker(List<Mark> found) {
            this.found = found;
        }

        @Override
        public Optional<Void> accept(Style base, String text) {
            StringDecomposer.iterateFormatted(text, base, (index, style, codePoint) -> {
                add(offset + index, style, codePoint);
                return true;
            });
            offset += text.length();
            return Optional.empty();
        }

        private void add(int index, Style style, int codePoint) {
            if (marks.size() < found.size() && index >= found.get(marks.size()).start) {
                Mark mark = found.get(marks.size());
                String id = "betterui:badge" + marks.size();
                marks.put(id, mark);
                characters.add(FormattedText.of(PLACEHOLDER, Style.EMPTY.withInsertion(id)));
                markEnd = mark.end;
            }
            if (index >= markEnd) {
                characters.add(FormattedText.of(Character.toString(codePoint), style));
            }
        }
    }
}
