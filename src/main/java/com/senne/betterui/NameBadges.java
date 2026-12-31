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
import net.minecraft.ChatFormatting;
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
    // The disc of an icon; like a rank badge it casts its shadow past its width.
    private static final int ICON_WIDTH = CosmeticBadges.SIZE - 1;
    private static final String ELLIPSIS = "...";
    // Marks the letters on a name plate; compared by identity, so no insertion from the server passes for it.
    private static final String PLATED = new String("betterui:plated");
    // Four and a half blocks, enough for a rank, an earned badge and most titles in front of a name of average length.
    private static final int NAME_TAG_ROOM = 180;
    // Weak keys are compared by identity, unlike entities, which are equal when their ids are.
    private static final Map<AbstractClientPlayer, NameTag> NAME_TAGS = new MapMaker().weakKeys().makeMap();
    @Nullable
    private static Split last;
    @Nullable
    private static WorldName world;

    /** The equipped badge cosmetic in the tint that its glyph has. */
    record Icon(int codePoint, int rgb) {
    }

    /** Either text, a badge or an icon, with the pixels to leave free in front of it; text can stand on a name plate. */
    record Piece(@Nullable FormattedCharSequence text, @Nullable RankBadges.Badge badge, @Nullable Icon icon, int gap,
            @Nullable NamePlates.Plate plate) {
    }

    /** The pixels of a line that a name plate takes, from its left edge. */
    record Span(int from, int to) {
    }

    /** What takes the place of a range of the name. */
    private record Mark(int start, int end, @Nullable RankBadges.Badge badge, @Nullable Icon icon) {
    }

    /** The offsets of the letters that go on a name plate. */
    private record Range(int start, int end) {
    }

    /** The pieces of a name in visual order, which like vanilla's own visual order only depend on the language. */
    private record Split(Component name, Language language, boolean badges, @Nullable NamePlates.Plate plate,
            List<Piece> pieces) {
    }

    /** What a name that is too wide loses, from first to last; the player's own name is only shortened. */
    private enum Keep {
        TITLE, TEXT, RANK, NAME
    }

    /** A label with the whitespace behind it, or a stretch of text. */
    private record Part(List<TabPlaytime.Cell> cells, Keep keep, int width) {
    }

    @FunctionalInterface
    interface Placer {
        void place(Piece piece, int x);
    }

    private NameBadges() {
    }

    public static int width(Font original, Component name) {
        return width(original, name, null);
    }

    /** The width in the tab list with a name plate, which adds nothing when the line does not show the plate's name. */
    static int width(Font original, Component name, @Nullable NamePlates.Plate plate) {
        Font font = UiFonts.select(original);
        List<Piece> pieces = pieces(name, plate);
        return pieces.isEmpty() ? font.width(name) : Mth.ceil(place(font.getSplitter(), pieces, (piece, x) -> {
        }));
    }

    /** Where {@link #draw} puts the plate, or null when the line does not show the plate's name. */
    static @Nullable Span plateSpan(Font original, Component name, NamePlates.Plate plate) {
        StringSplitter splitter = UiFonts.select(original).getSplitter();
        List<Span> spans = new ArrayList<>();
        place(splitter, pieces(name, plate), (piece, x) -> {
            if (piece.plate != null) {
                spans.add(new Span(x, Mth.ceil(x + splitter.stringWidth(piece.text) + NamePlates.EXTRA_WIDTH)));
            }
        });
        return spans.isEmpty() ? null : new Span(spans.getFirst().from, spans.getLast().to);
    }

    /** The width above a player, with the name plate of the {@link #nameTag} that was asked for last. */
    public static int worldWidth(Font original, Component name) {
        return worldName(original, name).width;
    }

    // Vanilla measures and draws the name tag right after it was asked for.
    private static WorldName worldName(Font original, Component name) {
        if (world == null || world.name != name || !world.current(original)) {
            world = new WorldName(original, name, NamePlates.find(name).orElse(null));
        }
        return world;
    }

    /** The name to draw above a player: the line that Home and the tab list show, or else that of vanilla. */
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
        return !pieces(name, null).isEmpty();
    }

    /** Draws the name like {@link GuiGraphics#drawString}, or returns false when it has no badges and no gradient. */
    public static boolean draw(GuiGraphics g, Font original, Component name, int x, int y, int color) {
        return draw(g, original, name, x, y, color, null);
    }

    /** {@link #draw} with the player's name on a name plate, if there is one. */
    static boolean draw(GuiGraphics g, Font original, Component name, int x, int y, int color,
            @Nullable NamePlates.Plate plate) {
        List<Piece> pieces = pieces(name, plate);
        int visible = visible(color);
        if (pieces.isEmpty()) {
            FormattedCharSequence text = name.getVisualOrderText();
            if (!NameGlint.gradient(playerName(text))) {
                return false;
            }
            g.drawString(original, text, x, y, color);
            glint(g, original, text, x, y, visible >>> 24);
            return true;
        }
        Font font = UiFonts.select(original);
        ChatLine.TextDrawer drawer = (text, textX) -> g.drawString(font, text, textX, y, visible);
        boolean plated = pieces.stream().anyMatch(piece -> piece.plate != null);
        place(font.getSplitter(), pieces, (piece, at) -> {
            if (piece.badge != null) {
                BadgeRenderer.draw(g, piece.badge, x + at, y, visible >>> 24, drawer);
            } else if (piece.icon != null) {
                CosmeticBadges.draw(g, piece.icon.codePoint, piece.icon.rgb, x + at, y, visible >>> 24);
            } else if (piece.plate != null) {
                onPlate(g, font, piece.text, piece.plate, x + at, y, visible);
            } else {
                drawer.draw(piece.text, x + at);
                if (!plated && piece == pieces.getLast()) {
                    glint(g, font, piece.text, x + at, y, visible >>> 24);
                }
            }
        });
        return true;
    }

    private static void onPlate(GuiGraphics g, Font font, FormattedCharSequence name, NamePlates.Plate plate, int x, int y,
            int color) {
        int alpha = color >>> 24;
        int textX = x + NamePlates.TEXT_OFFSET;
        FormattedCharSequence readable = NamePlates.readable(name, plate);
        NamePlates.frame(g, plate, x, y, Mth.ceil(font.getSplitter().stringWidth(name)), alpha, readable);
        NamePlates.drawName(g, font, readable, plate, textX, y, alpha);
        glint(g, font, readable, textX, y, alpha);
    }

    private static void glint(GuiGraphics g, Font font, FormattedCharSequence text, int x, int y, int alpha) {
        float before = font.getSplitter().stringWidth(beforePlayerName(text));
        NameGlint.draw(g, font, playerName(text), x + before, y, alpha);
    }

    static FormattedCharSequence playerName(FormattedCharSequence text) {
        return letters(text, nameStart(text), Integer.MAX_VALUE);
    }

    static FormattedCharSequence beforePlayerName(FormattedCharSequence text) {
        return letters(text, 0, nameStart(text));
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

    /** Draws the name like {@link Font#drawInBatch} without a shadow, or returns false when vanilla draws it the same. */
    public static boolean drawInWorld(Font original, Component name, float x, float y, int color, Matrix4f pose,
            MultiBufferSource buffers, Font.DisplayMode mode, int background, int light) {
        return worldName(original, name).draw(x, y, visible(color), pose, buffers, mode, background, light);
    }

    // The same as Font.adjustColor, which is private.
    private static int visible(int color) {
        return (color & 0xFC000000) == 0 ? color | 0xFF000000 : color;
    }

    /** Puts the pieces next to each other, each on a whole pixel, and returns where the last one ends. */
    static float place(StringSplitter splitter, List<Piece> pieces, Placer placer) {
        float end = 0;
        for (Piece piece : pieces) {
            int x = Mth.ceil(end) + piece.gap;
            placer.place(piece, x);
            end = x + (piece.badge != null ? RankBadges.width(piece.badge)
                    : piece.icon != null ? ICON_WIDTH
                    : splitter.stringWidth(piece.text) + (piece.plate != null ? NamePlates.EXTRA_WIDTH : 0));
        }
        return end;
    }

    /** The pieces of the name, or none when it has no badges and no plate. */
    static List<Piece> pieces(Component name, @Nullable NamePlates.Plate plate) {
        boolean badges = ChatConfig.rankBadges();
        if (!badges && plate == null) {
            return List.of();
        }
        // Vanilla measures and draws the same name several times in a row.
        Language language = Language.getInstance();
        Split split = last;
        if (split == null || split.name != name || split.language != language || split.badges != badges
                || !Objects.equals(split.plate, plate)) {
            split = new Split(name, language, badges, plate, split(name, language, plate));
            last = split;
        }
        return split.pieces;
    }

    private static List<Piece> split(Component name, Language language, @Nullable NamePlates.Plate plate) {
        name = ranked(name);
        List<Mark> marks = new ArrayList<>();
        if (ChatConfig.rankBadges()) {
            for (RankBadges.Badge badge : RankBadges.find(name, 0, name.getString().length())) {
                marks.add(new Mark(badge.start(), badge.end(), badge, null));
            }
            List<TabPlaytime.Cell> cells = TabPlaytime.cells(name);
            int index = cosmetic(cells);
            if (index >= 0) {
                TabPlaytime.Cell cell = cells.get(index);
                marks.add(new Mark(cell.offset(), cell.offset() + Character.charCount(cell.codePoint()), null,
                        new Icon(cell.codePoint(), cell.style().getColor().getValue())));
                marks.sort(Comparator.comparingInt(Mark::start));
            }
        }
        Range plated = plate == null ? null : range(name, plate.name());
        if (marks.isEmpty() && plated == null) {
            return List.of();
        }
        Marker marker = new Marker(marks, plated);
        name.visit(marker, Style.EMPTY);
        Collector collector = new Collector(marker.marks, plate);
        language.getVisualOrder(FormattedText.composite(marker.characters)).accept(collector);
        collector.addText();
        return collector.pieces;
    }

    /** Where the line shows the player's name, or null when it does not. */
    private static @Nullable Range range(Component line, String player) {
        List<TabPlaytime.Cell> cells = TabPlaytime.cells(line);
        String text = TabPlaytime.join(cells).getString();
        int start = wordStart(text, player);
        if (start < 0) {
            return null;
        }
        int first = text.codePointCount(0, start);
        TabPlaytime.Cell end = cells.get(first + player.codePointCount(0, player.length()) - 1);
        return new Range(cells.get(first).offset(), end.offset() + Character.charCount(end.codePoint()));
    }

    /** Where the name of the player starts as a word of its own, or -1. */
    private static int wordStart(String line, String player) {
        int start = line.lastIndexOf(player);
        while (start >= 0 && (inName(line, start - 1) || inName(line, start + player.length()))) {
            start = line.lastIndexOf(player, start - 1);
        }
        return start;
    }

    private static boolean inName(String line, int index) {
        return index >= 0 && index < line.length() && (Character.isLetterOrDigit(line.charAt(index)) || line.charAt(index) == '_');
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
        private @Nullable WorldName shown;

        void follow(@Nullable Component current) {
            if (line != current || shown != null && shown.resized()) {
                line = current;
                shown = null;
            }
        }

        Component show(Font font, Component name, String player, @Nullable PlayerTeam team) {
            if (shown == null || !shown.current(font) || !name.equals(vanilla)) {
                vanilla = name;
                shown = line == null || !isVanilla(name, player, team) ? new WorldName(font, name, null)
                        : decorated(font, line, name, player, team);
            }
            world = shown;
            return shown.name;
        }

        private static WorldName decorated(Font font, Component line, Component name, String player, @Nullable PlayerTeam team) {
            PlayerStage.Tag home = HomeView.tag(line, "", player);
            Component shown = home.name();
            if (!replaces(shown, player, team)) {
                int start = team == null ? 0 : TabPlaytime.cells(team.getPlayerPrefix()).size();
                shown = Cosmetics.of(line, player).addTo(font, name, start);
            }
            return new WorldName(font, shown, home.plate());
        }

        /** Whether the line surely names the player, by nickname only behind a label, and shows all that the team adds. */
        private static boolean replaces(Component line, String player, @Nullable PlayerTeam team) {
            Component plain = TabPlaytime.join(TabPlaytime.cells(line));
            String text = plain.getString();
            if (team != null && (team.getColor() != ChatFormatting.RESET || !text.contains(words(team.getPlayerPrefix()))
                    || !text.contains(words(team.getPlayerSuffix())))) {
                return false;
            }
            int name = wordStart(text, player);
            if (name >= 0 && text.substring(name + player.length()).isBlank()) {
                return true;
            }
            List<RankBadges.Badge> labels = RankBadges.find(plain, 0, text.length());
            return !labels.isEmpty() && !text.substring(labels.getLast().end()).isBlank();
        }

        private static String words(Component part) {
            return TabPlaytime.join(TabPlaytime.cells(part)).getString().strip();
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
            return width(font, titled) <= NAME_TAG_ROOM ? titled : untitled;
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
            int name = wordStart(line, player);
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
        private final List<Piece> pieces = new ArrayList<>();
        private final List<FormattedCharSequence> run = new ArrayList<>();
        private final @Nullable NamePlates.Plate plate;
        private boolean plated;

        private Collector(Map<String, Mark> marks, @Nullable NamePlates.Plate plate) {
            this.marks = marks;
            this.plate = plate;
        }

        @Override
        public boolean accept(int index, Style style, int codePoint) {
            Mark mark = marks.get(style.getInsertion());
            if (mark != null) {
                addText();
                add(null, mark.badge, mark.icon);
                return true;
            }
            boolean onPlate = style.getInsertion() == PLATED;
            if (onPlate != plated) {
                addText();
                plated = onPlate;
            }
            // Only the whitespace right behind a badge or icon is replaced by its gap.
            if (!run.isEmpty() || pieces.isEmpty() || pieces.getLast().text != null || !Character.isWhitespace(codePoint)) {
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
            pieces.add(new Piece(text, badge, icon, behindMark ? GAP : 0, text != null && plated ? plate : null));
        }
    }

    // Resolves legacy color codes first, so text after a badge keeps the color that was set in front of it.
    private static final class Marker implements FormattedText.StyledContentConsumer<Void> {
        private final List<Mark> found;
        // Looked up by identity, so an insertion from the server is never taken for a badge.
        private final Map<String, Mark> marks = new IdentityHashMap<>();
        private final List<FormattedText> characters = new ArrayList<>();
        private final @Nullable Range plated;
        private int offset;
        private int markEnd;

        private Marker(List<Mark> found, @Nullable Range plated) {
            this.found = found;
            this.plated = plated;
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
                boolean onPlate = plated != null && index >= plated.start && index < plated.end;
                characters.add(FormattedText.of(Character.toString(codePoint), onPlate ? style.withInsertion(PLATED) : style));
            }
        }
    }
}
