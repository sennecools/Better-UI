package com.senne.betterui;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.FormattedCharSink;
import net.minecraft.util.Mth;
import net.minecraft.util.StringDecomposer;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/** Measures and draws a player name with its rank labels as badges, in the tab list and above the player. */
public final class NameBadges {
    // A letter, because the bidirectional algorithm has to treat a badge like the Latin label it stands for.
    private static final String PLACEHOLDER = "A";
    private static final int GAP = 2;
    private static final String ELLIPSIS = "...";
    @Nullable
    private static Split last;

    /** Either text or a badge, with the pixels to leave free in front of it. */
    private record Piece(@Nullable FormattedCharSequence text, @Nullable RankBadges.Badge badge, int gap) {
    }

    /** The pieces of a name in visual order, which like vanilla's own visual order only depend on the language. */
    private record Split(Component name, Language language, List<Piece> pieces) {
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
        Font font = UiFonts.select(original);
        List<Piece> pieces = pieces(name);
        return pieces.isEmpty() ? font.width(name) : Mth.ceil(place(font.getSplitter(), pieces, (piece, x) -> {
        }));
    }

    /** The name itself when it fits in {@code room} pixels, or else as much of it as does. */
    public static Component fit(Font original, Component name, String player, int room) {
        if (width(original, name) <= Math.max(0, room)) {
            return name;
        }
        StringSplitter splitter = UiFonts.select(original).getSplitter();
        List<Part> parts = new Dissector(splitter, TabPlaytime.cells(name)).parts(player);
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

    /** Draws the name like {@link GuiGraphics#drawString}, or returns false when it has no badges. */
    public static boolean draw(GuiGraphics g, Font original, Component name, int x, int y, int color) {
        List<Piece> pieces = pieces(name);
        if (pieces.isEmpty()) {
            return false;
        }
        Font font = UiFonts.select(original);
        int visible = visible(color);
        ChatLine.TextDrawer drawer = (text, textX) -> g.drawString(font, text, textX, y, visible);
        place(font.getSplitter(), pieces, (piece, at) -> {
            if (piece.badge == null) {
                drawer.draw(piece.text, x + at);
            } else {
                BadgeRenderer.draw(g, font, piece.badge, x + at, y, visible >>> 24, drawer);
            }
        });
        return true;
    }

    /** Draws the name like {@link Font#drawInBatch} without a shadow, or returns false when it has no badges. */
    public static boolean drawInWorld(Font original, Component name, float x, float y, int color, Matrix4f pose,
            MultiBufferSource buffers, Font.DisplayMode mode, int background, int light) {
        List<Piece> pieces = pieces(name);
        if (pieces.isEmpty()) {
            return false;
        }
        Font font = UiFonts.select(original);
        int visible = visible(color);
        float width = place(font.getSplitter(), pieces, (piece, at) -> {
            if (piece.badge == null) {
                font.drawInBatch(piece.text, x + at, y, visible, false, pose, buffers, mode, 0, light);
            } else {
                BadgeRenderer.drawInWorld(font, piece.badge, x + at, y, visible, pose, buffers, mode, light);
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
            end = x + (piece.badge == null ? splitter.stringWidth(piece.text) : RankBadges.width(splitter, piece.badge));
        }
        return end;
    }

    /** The pieces of the name, or none when it has no badges. */
    private static List<Piece> pieces(Component name) {
        if (!ChatConfig.rankBadges()) {
            return List.of();
        }
        // Vanilla measures and draws the same name several times in a row.
        Language language = Language.getInstance();
        Split split = last;
        if (split == null || split.name != name || split.language != language) {
            split = new Split(name, language, split(name, language));
            last = split;
        }
        return split.pieces;
    }

    private static List<Piece> split(Component name, Language language) {
        List<RankBadges.Badge> badges = RankBadges.find(name, 0, name.getString().length());
        if (badges.isEmpty()) {
            return List.of();
        }
        Marker marker = new Marker(badges);
        name.visit(marker, Style.EMPTY);
        Collector collector = new Collector(marker.marks);
        language.getVisualOrder(FormattedText.composite(marker.characters)).accept(collector);
        collector.addText();
        return collector.pieces;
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
            List<TabPlaytime.Cell> part = cells.subList(line.codePointCount(0, from), line.codePointCount(0, to));
            boolean drawn = badge != null && ChatConfig.rankBadges();
            parts.add(new Part(part, keep, drawn ? RankBadges.width(splitter, badge) + GAP
                    : Mth.ceil(splitter.stringWidth(TabPlaytime.join(part)))));
        }
    }

    /** Collects the pieces in visual order, with a fixed gap behind every badge in place of any whitespace there. */
    private static final class Collector implements FormattedCharSink {
        private final Map<String, RankBadges.Badge> marks;
        private final List<Piece> pieces = new ArrayList<>();
        private final List<FormattedCharSequence> run = new ArrayList<>();

        private Collector(Map<String, RankBadges.Badge> marks) {
            this.marks = marks;
        }

        @Override
        public boolean accept(int index, Style style, int codePoint) {
            RankBadges.Badge badge = marks.get(style.getInsertion());
            if (badge != null) {
                addText();
                add(null, badge);
            } else if (!run.isEmpty() || pieces.isEmpty() || !Character.isWhitespace(codePoint)) {
                run.add(FormattedCharSequence.codepoint(codePoint, style));
            }
            return true;
        }

        private void addText() {
            if (!run.isEmpty()) {
                add(FormattedCharSequence.composite(List.copyOf(run)), null);
                run.clear();
            }
        }

        private void add(@Nullable FormattedCharSequence text, @Nullable RankBadges.Badge badge) {
            boolean behindBadge = !pieces.isEmpty() && pieces.getLast().badge != null;
            pieces.add(new Piece(text, badge, behindBadge ? GAP : 0));
        }
    }

    // Resolves legacy color codes first, so text after a badge keeps the color that was set in front of it.
    private static final class Marker implements FormattedText.StyledContentConsumer<Void> {
        private final List<RankBadges.Badge> badges;
        // Looked up by identity, so an insertion from the server is never taken for a badge.
        private final Map<String, RankBadges.Badge> marks = new IdentityHashMap<>();
        private final List<FormattedText> characters = new ArrayList<>();
        private int offset;
        private int badgeEnd;

        private Marker(List<RankBadges.Badge> badges) {
            this.badges = badges;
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
            if (marks.size() < badges.size() && index >= badges.get(marks.size()).start()) {
                RankBadges.Badge badge = badges.get(marks.size());
                String id = "betterui:badge" + marks.size();
                marks.put(id, badge);
                characters.add(FormattedText.of(PLACEHOLDER, Style.EMPTY.withInsertion(id)));
                badgeEnd = badge.end();
            }
            if (index >= badgeEnd) {
                characters.add(FormattedText.of(Character.toString(codePoint), style));
            }
        }
    }
}
