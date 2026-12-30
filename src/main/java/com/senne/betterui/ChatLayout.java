package com.senne.betterui;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.IntPredicate;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.FormattedCharSink;
import net.minecraft.util.Mth;
import net.minecraft.util.StringDecomposer;
import org.jetbrains.annotations.Nullable;

/**
 * A wrapped chat line that keeps its literal text and draws server icons, heads, reply connectors, badges, icons, emotes and
 * reactions in it, a name plate behind the sender and a glint over a sender name with a gradient.
 */
public final class ChatLayout implements ChatLine {
    static final int HEAD_ADVANCE = 11;
    static final int REPLY_ADVANCE = 16;
    static final int EMOTE_SIZE = 9;
    static final int EMOTE_ADVANCE = 10;
    static final int BADGE_GAP = 3;
    /** The icon badge of the server that this player is on, or null while it is unknown. */
    static Supplier<RankBadges.Badge> ownServer = ChatOrigin::local;
    // Like that of a rank, without the shadow to its right.
    private static final int EARNED_WIDTH = CosmeticBadges.SIZE - 1;
    private static final char UNBREAKABLE_SPACE = '\u00A0';
    private static final TextColor QUOTE = TextColor.fromRgb(MenuPainter.Tone.IDLE.color & 0xFFFFFF);
    private static final FormattedCharSequence INDENT = FormattedCharSequence.codepoint(' ', Style.EMPTY);
    private static final Pattern LINK = Pattern.compile("https?://[^\\s<>\"|§]*[^\\s<>\"|§.,!?;:'()\\[\\]{}*]", Pattern.CASE_INSENSITIVE);

    private final Component message;
    @Nullable
    private final ChatTokens.Sender sender;
    private final IntList codePoints = new IntArrayList();
    private final List<Style> styles = new ArrayList<>();
    private final List<Inline> inlines = new ArrayList<>();
    // The code points of the sender name, none without a gradient on it.
    private final int nameFrom;
    private final int nameTo;
    // Images that failed, which this line shows as a link.
    private final Set<String> waiting = new HashSet<>();
    // Hit tests follow the last drawn frame, because only drawing tells whether the head is available.
    private boolean headShown;

    record Link(int start, int end, ClickEvent click) {
    }

    /** A reaction needs its image and stays text without it; a pill is always drawn, with its emoji as text when there is no image. */
    private enum Kind {
        HEAD, REPLY, BADGE, EARNED, ICON, EMOTE, REACTION, PILL, PLATE, COLON, GAP, MOVED, INDENT
    }

    /** The badge from the wardrobe that a sender wears, in the color of its glyph. */
    private record Earned(int codePoint, int rgb) {
    }

    /**
     * What is drawn for text; the number is the count of a reaction, or the width of an empty space or the one behind a badge.
     * A rank carries the earned badge that its sender wears.
     */
    private record Picture(Kind kind, @Nullable ChatTokens.Token emote, int number, @Nullable RankBadges.Badge badge,
            @Nullable Earned earned, @Nullable String icon, @Nullable NamePlates.Plate plate) {
        static final Picture HEAD = empty(Kind.HEAD, 0);
        static final Picture REPLY = empty(Kind.REPLY, 0);
        static final Picture COLON = empty(Kind.COLON, 0);
        /** Text whose picture stands somewhere else on the line. */
        static final Picture MOVED = empty(Kind.MOVED, 0);

        private static Picture empty(Kind kind, int width) {
            return new Picture(kind, null, width, null, null, null, null);
        }

        static Picture gap(int width) {
            return empty(Kind.GAP, width);
        }

        static Picture indent(int width) {
            return empty(Kind.INDENT, width);
        }

        static Picture emote(ChatTokens.Token token) {
            return new Picture(Kind.EMOTE, token, 0, null, null, null, null);
        }

        static Picture reaction(ChatReactions.Reaction reaction) {
            return new Picture(reaction.emoji().named() ? Kind.REACTION : Kind.PILL, reaction.emoji(), reaction.count(), null, null, null, null);
        }

        static Picture badge(RankBadges.Badge badge, @Nullable Earned earned) {
            return new Picture(Kind.BADGE, null, 0, badge, earned, null, null);
        }

        static Picture earned(Earned earned) {
            return new Picture(Kind.EARNED, null, 0, null, earned, null, null);
        }

        static Picture icon(String icon) {
            return new Picture(Kind.ICON, null, 0, null, null, icon, null);
        }

        static Picture plate(NamePlates.Plate plate) {
            return new Picture(Kind.PLATE, null, 0, null, null, null, plate);
        }

        Picture spaced(int gap) {
            return new Picture(kind, emote, gap, badge, earned, icon, plate);
        }

        Style style(Style literal) {
            return badge == null ? literal : badge.style();
        }

        int advance(StringSplitter splitter, Style style, @Nullable ChatMedia.Frame frame) {
            return switch (kind) {
                case HEAD -> HEAD_ADVANCE;
                case REPLY -> REPLY_ADVANCE;
                case BADGE -> RankBadges.width(badge) + (earned == null ? 0 : BADGE_GAP + EARNED_WIDTH) + number;
                case EARNED -> EARNED_WIDTH + number;
                case ICON -> ChatIcons.ADVANCE;
                case EMOTE -> EMOTE_ADVANCE;
                case REACTION, PILL -> ChatReactions.width(splitter, frame, emote, number);
                // Only what it adds to the name, which it keeps.
                case PLATE -> NamePlates.EXTRA_WIDTH;
                case COLON -> Mth.ceil(splitter.stringWidth(colon(style)));
                case GAP, MOVED, INDENT -> number;
            };
        }

        /** The most it can take up, whether or not its image is there yet. */
        int reserved(StringSplitter splitter, Style style) {
            return switch (kind) {
                case REACTION -> ChatReactions.width(splitter, number);
                case PILL -> Math.max(ChatReactions.width(splitter, number), advance(splitter, style, null));
                default -> advance(splitter, style, null);
            };
        }
    }

    /** The UTF-16 offsets in the message of the text that belongs to a picture. */
    private record Span(Picture picture, int start, int end) {
    }

    /** What stands in front of the line of a sender, which starts at the UTF-16 offset {@code start}. */
    private record Front(int start, List<Picture> pictures) {
        int width(StringSplitter splitter) {
            return pictures.stream().mapToInt(picture -> picture.reserved(splitter, Style.EMPTY)).sum();
        }
    }

    /** One character as it was, its span, what stands in front of its line and of itself, and the width that wrapping reserves. */
    private record Mark(@Nullable Span span, List<Picture> front, @Nullable String icon, int codePoint, Style style, float width) {
    }

    /** A picture and the code points of this line it takes the place of. */
    private record Inline(Picture picture, int from, int to, Style style) {
    }

    /** Either text or a picture; a plate is both. */
    private record Part(int x, float width, Style style, @Nullable FormattedCharSequence text, @Nullable Picture picture,
            @Nullable ChatMedia.Frame frame) {
    }

    private ChatLayout(FormattedCharSequence line, Component message, @Nullable ChatTokens.Sender sender, Style senderStyle,
            Map<String, Mark> marks, Set<String> failed) {
        this.message = message;
        this.sender = sender;
        StringBuilder text = new StringBuilder();
        List<Mark> marked = new ArrayList<>();
        line.accept((index, style, codePoint) -> {
            Mark mark = marks.get(style.getInsertion());
            Style original = mark == null ? style : mark.style;
            int literal = mark != null && mark.codePoint == ' ' ? ' ' : codePoint;
            if (original.getClickEvent() != null && failed.contains(original.getClickEvent().getValue())) {
                waiting.add(original.getClickEvent().getValue());
            }
            marked.add(mark);
            codePoints.add(literal);
            styles.add(original);
            text.appendCodePoint(literal);
            return true;
        });
        int named = sender == null ? -1 : text.indexOf(sender.name());
        int first = named < 0 ? 0 : text.codePointCount(0, named);
        int end = named < 0 ? 0 : first + sender.name().codePointCount(0, sender.name().length());
        boolean gradient = NameGlint.gradient(slice(first, end));
        nameFrom = gradient ? first : 0;
        nameTo = gradient ? end : 0;
        marked.stream().filter(Objects::nonNull).flatMap(mark -> mark.front.stream())
                .forEach(picture -> inlines.add(new Inline(picture, 0, 0, picture.style(senderStyle))));
        // Takes no text, so it has to come before whatever replaces the same character.
        for (int at = 0; at < marked.size(); at++) {
            Mark mark = marked.get(at);
            if (mark != null && mark.icon != null) {
                inlines.add(new Inline(Picture.icon(mark.icon), at, at, styles.get(at)));
            }
        }
        addMarked(marked, marks);
        if (ChatConfig.discordEmotes()) {
            for (ChatTokens.Token token : ChatTokens.emotes(text.toString())) {
                int from = text.codePointCount(0, token.start());
                int to = text.codePointCount(0, token.end());
                inlines.add(new Inline(Picture.emote(token), from, to, styles.get(from)));
            }
        }
        // Stable, so the head stays in front of a badge and a reaction in front of the emote inside it.
        inlines.sort(Comparator.comparingInt(Inline::from));
    }

    // A span that was broken over two lines stays text.
    private void addMarked(List<Mark> marked, Map<String, Mark> marks) {
        int to;
        for (int from = 0; from < marked.size(); from = to) {
            to = from + 1;
            Mark first = marked.get(from);
            if (first == null) {
                continue;
            }
            Span span = first.span;
            while (span != null && to < marked.size() && marked.get(to) != null && marked.get(to).span == span) {
                to++;
            }
            // Counts the marks, because the offsets of a span include color codes that are not visible.
            if (span != null && to - from == marks.values().stream().filter(mark -> mark.span == span).count()) {
                inlines.add(new Inline(span.picture, from, to, span.picture.style(first.style)));
            }
        }
    }

    public static List<FormattedCharSequence> wrap(Component message, int maxWidth, Font font,
            Function<FormattedText, List<FormattedCharSequence>> vanilla) {
        return wrap(message, maxWidth, InlineImageLine.lineHeight(), UiFonts.select(font).getSplitter(),
                Minecraft.getInstance().options.chatColors().get(), vanilla);
    }

    static List<FormattedCharSequence> wrap(Component original, int maxWidth, int lineHeight, StringSplitter splitter, boolean colors,
            Function<FormattedText, List<FormattedCharSequence>> vanilla) {
        if (!ChatConfig.overridesEnabled()) {
            return vanilla.apply(original);
        }
        List<WelcomeBanner> welcome = WelcomeBanner.lines(original, maxWidth, lineHeight);
        if (!welcome.isEmpty()) {
            return new ArrayList<>(welcome);
        }
        List<LevelLine> level = LevelLine.lines(original, maxWidth, splitter, colors);
        if (!level.isEmpty()) {
            return new ArrayList<>(level);
        }
        boolean senders = ChatConfig.chatHeads() || ChatConfig.rankBadges();
        DiscordReply answer = senders && ChatConfig.replyBanners() ? DiscordReply.of(original).orElse(null) : null;
        Component message = answer == null ? original : answer.message();
        String text = message.getString();
        ChatReply.Match reply = ChatReply.parse(text);
        int body = reply == null ? 0 : reply.bodyStart();
        ChatReply.Match banner = ChatConfig.replyBanners() ? reply : null;
        List<ChatReactions.Reaction> reactions = ChatConfig.discordEmotes() ? ChatReactions.parse(text) : List.of();
        List<RankBadges.Badge> found = senders ? RankBadges.find(message, body, text.length()) : List.of();
        // Its name can no longer be read from the text, where "to Author" follows it.
        ChatTokens.Sender sender = answer != null ? answer.sender() : senders ? ChatTokens.sender(text, found) : null;
        List<Span> spans = spans(text, sender, banner, reactions, maxWidth, splitter);
        NamePlates.Plate plate = NamePlates.find(message).orElse(null);
        // Without heads and badges the line keeps its vanilla brackets, so this sender is only for the plate and the glint.
        ChatTokens.Sender named = sender != null ? sender : ChatTokens.sender(text);
        if (plate != null) {
            if (named != null && named.name().equals(plate.name())) {
                spans.add(new Span(Picture.plate(plate), named.start(), named.end()));
            }
        }
        List<Link> links = links(text);
        // An image in a quote stays a link, because the message it comes from already shows it.
        List<InlineImages.Image> images = ChatConfig.inlineImages()
                ? InlineImages.find(message, text, links).stream().filter(image -> image.start() >= body).toList()
                : List.of();
        List<ChatIcons.Spot> icons = maxWidth < ChatIcons.ADVANCE ? List.of() : ChatIcons.find(message);
        spans.addAll(replacingIcons(icons, spans, images));
        Front front = new Front(sender == null ? 0 : text.lastIndexOf('\n', sender.start()) + 1, new ArrayList<>());
        if (ChatConfig.rankBadges()) {
            List<RankBadges.Badge> free = free(found, spans, links, images);
            RankBadges.Badge tag = sender == null ? null : serverTag(free, front.start, sender);
            RankBadges.Badge server = tag == null && isLocal(text, sender) ? ownServer.get() : tag;
            if (server != null) {
                front.pictures.add(Picture.badge(server, null).spaced(BADGE_GAP));
            }
            if (sender != null && ChatConfig.chatHeads()) {
                front.pictures.add(Picture.HEAD);
            }
            List<Span> badges = badges(free, tag, front, sender, maxWidth, splitter);
            Span glyph = sender == null || sender.discord() ? null : earned(message, front.start, sender, found);
            if (glyph != null && spans.stream().noneMatch(span -> span.start < glyph.end && glyph.start < span.end)) {
                wear(badges, glyph, sender, maxWidth - front.width(splitter), splitter);
            }
            spans.addAll(spaced(text, badges, sender));
        } else if (sender != null) {
            front.pictures.add(Picture.HEAD);
        }
        spans.sort(Comparator.comparingInt(Span::start));
        List<ChatIcons.Spot> inserted = icons.stream()
                .filter(icon -> icon.start() == icon.end())
                .filter(icon -> spans.stream().noneMatch(span -> span.start < icon.start() && icon.start() < span.end))
                .toList();
        if (front.pictures.isEmpty() && spans.isEmpty() && links.isEmpty() && images.isEmpty() && inserted.isEmpty()) {
            return decorate(vanilla.apply(message), message, named, Style.EMPTY, new IdentityHashMap<>(), Set.of());
        }
        Set<String> failed = new HashSet<>();
        List<InlineImages.Image> shown = new ArrayList<>();
        Map<String, InlineImages.Slot> slots = new LinkedHashMap<>();
        for (InlineImages.Image image : images) {
            InlineImages.Slot slot = InlineImages.slot(image.url());
            if (slot.failed()) {
                failed.add(image.url());
            } else {
                shown.add(image);
                slots.put(image.url(), slot);
            }
        }
        Restyler restyler = new Restyler(front, sender, spans, inserted, banner, links, shown, colors, splitter);
        message.visit(restyler, Style.EMPTY);
        FormattedText restyled = restyler.finish();
        List<FormattedCharSequence> lines =
                restyler.marks.isEmpty() ? vanilla.apply(restyled) : split(restyled, maxWidth, splitter, restyler.marks);
        List<FormattedCharSequence> decorated = decorate(lines, message, named, restyler.senderStyle, restyler.marks, failed);
        if (!shown.isEmpty()) {
            decorated.removeIf(ChatLayout::isBlank);
            slots.forEach((url, slot) -> decorated.addAll(slot.lines(url, maxWidth, lineHeight)));
        }
        return decorated;
    }

    private static List<Span> spans(String text, @Nullable ChatTokens.Sender sender, @Nullable ChatReply.Match reply,
            List<ChatReactions.Reaction> reactions, int maxWidth, StringSplitter splitter) {
        List<Span> spans = new ArrayList<>();
        int bracket = sender == null ? -1 : ChatTokens.openingBracket(text, sender);
        if (bracket != -1) {
            spans.add(new Span(Picture.gap(0), bracket, bracket + 1));
            spans.add(new Span(Picture.COLON, sender.end(), sender.end() + 1));
        }
        if (reply != null) {
            // The spaces in front of a marker can include empty lines, which stay.
            int line = text.lastIndexOf('\n', reply.end() - 1) + 1;
            spans.add(new Span(Picture.REPLY, Math.max(reply.start(), line), reply.end()));
        }
        int space = Mth.ceil(splitter.stringWidth(INDENT));
        int end = -1;
        for (ChatReactions.Reaction reaction : reactions) {
            if (end == -1) {
                spans.add(new Span(Picture.indent(space), ChatReactions.labelStart(text), reaction.start()));
            } else {
                spans.addAll(gap(IntStream.range(end, reaction.start()).toArray(), space));
            }
            Picture picture = Picture.reaction(reaction);
            // One that cannot fit on a line stays text, so it still wraps.
            if (picture.reserved(splitter, Style.EMPTY) <= maxWidth) {
                spans.add(new Span(picture, reaction.start(), reaction.end()));
            }
            end = reaction.end();
        }
        return spans;
    }

    private static List<Span> replacingIcons(List<ChatIcons.Spot> icons, List<Span> spans, List<InlineImages.Image> images) {
        return icons.stream()
                .filter(icon -> icon.start() < icon.end())
                .filter(icon -> spans.stream().noneMatch(span -> span.start < icon.end() && icon.start() < span.end))
                .filter(icon -> images.stream().noneMatch(image -> image.start() < icon.end() && icon.start() < image.end()))
                .map(icon -> new Span(Picture.icon(icon.icon()), icon.start(), icon.end()))
                .toList();
    }

    // Only the last character gets the width, because a line that breaks at the gap drops that one.
    private static List<Span> gap(int[] characters, int width) {
        List<Span> gap = new ArrayList<>();
        for (int index = 0; index < characters.length; index++) {
            gap.add(new Span(Picture.gap(index == characters.length - 1 ? width : 0), characters[index], characters[index] + 1));
        }
        return gap;
    }

    /** The badges with a small gap to a badge or the sender name behind them, in place of any spaces there; moved text leaves none. */
    private static List<Span> spaced(String text, List<Span> badges, @Nullable ChatTokens.Sender sender) {
        List<Span> spaced = new ArrayList<>();
        for (Span badge : badges) {
            IntList spaces = new IntArrayList();
            boolean moved = badge.picture.kind == Kind.MOVED;
            int gap = moved ? 0 : BADGE_GAP;
            boolean[] followed = {moved};
            StringDecomposer.iterateFormatted(text, badge.end, Style.EMPTY, Style.EMPTY, (index, style, codePoint) -> {
                if (codePoint == ' ') {
                    return spaces.add(index);
                }
                followed[0] |= isName(sender, index) || badges.stream().anyMatch(next -> next.start == index);
                return false;
            });
            if (followed[0] && spaces.isEmpty()) {
                spaced.add(new Span(badge.picture.spaced(gap), badge.start, badge.end));
                continue;
            }
            spaced.add(badge);
            if (followed[0]) {
                spaced.addAll(gap(spaces.toIntArray(), gap));
            }
        }
        return spaced;
    }

    private static List<RankBadges.Badge> free(List<RankBadges.Badge> found, List<Span> spans, List<Link> links,
            List<InlineImages.Image> images) {
        BitSet taken = new BitSet();
        spans.forEach(span -> taken.set(span.start, span.end));
        links.forEach(link -> taken.set(link.start, link.end));
        images.forEach(image -> taken.set(image.start(), image.end()));
        return found.stream().filter(badge -> taken.get(badge.start(), badge.end()).isEmpty()).toList();
    }

    /** The label in front of a name that says which server or chat it comes from. */
    @Nullable
    private static RankBadges.Badge serverTag(List<RankBadges.Badge> badges, int line, ChatTokens.Sender sender) {
        return badges.stream()
                .filter(badge -> badge.icon() != null && badge.start() >= line && badge.end() <= sender.start())
                .findFirst().orElse(null);
    }

    // Mods also print lines such as "[Shop] Notice: closed", so outside the vanilla format only a listed player counts.
    private static boolean isLocal(String text, @Nullable ChatTokens.Sender sender) {
        return sender != null && !sender.discord()
                && (ChatTokens.openingBracket(text, sender) != -1 || RankBadges.online.test(sender.name()));
    }

    // A badge that cannot fit on a line together with what stands in front of it stays text, so it still wraps.
    private static List<Span> badges(List<RankBadges.Badge> found, @Nullable RankBadges.Badge tag, Front front,
            @Nullable ChatTokens.Sender sender, int maxWidth, StringSplitter splitter) {
        List<Span> badges = new ArrayList<>();
        for (RankBadges.Badge badge : found) {
            boolean behindFront = sender != null && badge.start() >= front.start && badge.start() < sender.end();
            if (badge == tag) {
                badges.add(new Span(Picture.MOVED, badge.start(), badge.end()));
            } else if ((behindFront ? front.width(splitter) : 0) + RankBadges.width(badge) <= maxWidth) {
                badges.add(new Span(Picture.badge(badge, null), badge.start(), badge.end()));
            }
        }
        return badges;
    }

    /** The glyph of the badge that a sender wears: a word of its own, with nothing but labels between it and the name. */
    @Nullable
    private static Span earned(Component message, int line, ChatTokens.Sender sender, List<RankBadges.Badge> labels) {
        TabPlaytime.Cell glyph = null;
        boolean apart = true;
        for (TabPlaytime.Cell cell : TabPlaytime.cells(message)) {
            int at = cell.offset();
            if (at >= sender.start()) {
                break;
            }
            if (at < line) {
                continue;
            }
            if (cell.codePoint() == ' ' || labels.stream().anyMatch(label -> at >= label.start() && at < label.end())) {
                apart = true;
            } else {
                glyph = apart && CosmeticBadges.known(cell.codePoint()) ? cell : null;
                apart = cell.codePoint() == '<';
            }
        }
        if (glyph == null || !apart) {
            return null;
        }
        TextColor tint = glyph.style().getColor();
        Earned earned = new Earned(glyph.codePoint(), tint == null ? 0xFFFFFF : tint.getValue());
        return new Span(Picture.earned(earned), glyph.offset(), glyph.offset() + Character.charCount(glyph.codePoint()));
    }

    /** Puts an earned badge behind the rank, also when its glyph stands in front of that; without a rank it stays in its place. */
    private static void wear(List<Span> badges, Span glyph, ChatTokens.Sender sender, int room, StringSplitter splitter) {
        for (int index = badges.size() - 1; index >= 0; index--) {
            Span span = badges.get(index);
            RankBadges.Badge rank = span.picture.badge;
            if (rank == null || rank.title() || rank.icon() != null || span.start < glyph.end || span.end > sender.start()) {
                continue;
            }
            Picture worn = Picture.badge(rank, glyph.picture.earned);
            if (worn.reserved(splitter, Style.EMPTY) <= room) {
                badges.set(index, new Span(worn, span.start, span.end));
                badges.add(new Span(Picture.MOVED, glyph.start, glyph.end));
                return;
            }
            break;
        }
        badges.add(glyph);
    }

    private static boolean isName(@Nullable ChatTokens.Sender sender, int index) {
        return sender != null && index >= sender.start() && index < sender.end();
    }

    private static boolean isBlank(FormattedCharSequence line) {
        // Not every line reports whether it was read to its end.
        boolean[] blank = {true};
        line.accept((index, style, codePoint) -> blank[0] = Character.isWhitespace(codePoint));
        return blank[0];
    }

    // Everything with an image keeps the width of its widest form here, so a picture that loads later never moves a line break.
    private static List<FormattedCharSequence> split(FormattedText text, int maxWidth, StringSplitter splitter, Map<String, Mark> marks) {
        StringSplitter reserving = new StringSplitter((codePoint, style) -> {
            Mark mark = marks.get(style.getInsertion());
            return mark == null ? splitter.stringWidth(FormattedCharSequence.codepoint(codePoint, style)) : mark.width;
        });
        List<FormattedCharSequence> lines = new ArrayList<>();
        reserving.splitLines(text, maxWidth, Style.EMPTY, (line, continued) -> {
            FormattedCharSequence visual = Language.getInstance().getVisualOrder(line);
            lines.add(continued ? FormattedCharSequence.composite(INDENT, visual) : visual);
        });
        return lines;
    }

    private static List<FormattedCharSequence> decorate(List<FormattedCharSequence> lines, Component message,
            @Nullable ChatTokens.Sender sender, Style senderStyle, Map<String, Mark> marks, Set<String> failed) {
        List<FormattedCharSequence> decorated = new ArrayList<>(lines.size());
        for (FormattedCharSequence line : lines) {
            ChatLayout layout = new ChatLayout(line, message, sender, senderStyle, marks, failed);
            boolean plain = marks.isEmpty() && layout.inlines.isEmpty() && layout.waiting.isEmpty() && layout.nameTo == 0;
            decorated.add(plain ? line : layout);
        }
        return decorated;
    }

    private static List<Link> links(String text) {
        List<Link> links = new ArrayList<>();
        Matcher matcher = LINK.matcher(text);
        while (matcher.find()) {
            if (ChatUrls.media(matcher.group())) {
                links.add(new Link(matcher.start(), matcher.end(), new ClickEvent(ClickEvent.Action.OPEN_URL, matcher.group())));
            }
        }
        return links;
    }

    @Override
    public boolean accept(FormattedCharSink sink) {
        return slice(0, codePoints.size()).accept(sink);
    }

    @Override
    public int draw(GuiGraphics graphics, Font font, int x, int y, int alpha, TextDrawer drawer) {
        waiting.forEach(InlineImages::request);
        headShown = false;
        Font selected = UiFonts.select(font);
        List<Part> parts = parts(selected.getSplitter(), at -> headShown = ChatHeads.draw(graphics, message, sender, x + at, y, alpha));
        for (Part part : parts) {
            int at = x + part.x;
            if (part.picture == null) {
                drawer.draw(part.text, at);
                glint(graphics, selected, part.text, at, y, alpha);
                continue;
            }
            switch (part.picture.kind) {
                case HEAD, GAP, MOVED, INDENT -> {
                    // A head is already drawn to find out whether it is available.
                }
                case REPLY -> ChatReply.draw(graphics, at, y, REPLY_ADVANCE, alpha);
                case BADGE -> {
                    BadgeRenderer.draw(graphics, part.picture.badge, at, y, alpha, drawer);
                    if (part.picture.earned != null) {
                        draw(graphics, part.picture.earned, at + RankBadges.width(part.picture.badge) + BADGE_GAP, y, alpha);
                    }
                }
                case EARNED -> draw(graphics, part.picture.earned, at, y, alpha);
                case ICON -> ChatIcons.draw(graphics, part.picture.icon, at, y - 1, alpha);
                case PLATE -> {
                    NamePlates.frame(graphics, part.picture.plate, at, y, Mth.ceil(part.width) - NamePlates.EXTRA_WIDTH, alpha,
                            part.text);
                    NamePlates.drawName(graphics, selected, part.text, part.picture.plate, at + NamePlates.TEXT_OFFSET, y, alpha,
                            drawer);
                    glint(graphics, selected, part.text, at + NamePlates.TEXT_OFFSET, y, alpha);
                }
                case EMOTE -> part.frame.draw(graphics, at, y - 1, EMOTE_SIZE, EMOTE_SIZE, alpha);
                case REACTION, PILL -> ChatReactions.draw(graphics, selected, part.frame, part.picture.emote, part.picture.number, at, y, alpha, drawer);
                case COLON -> drawer.draw(colon(part.style), at);
            }
        }
        return x + end(parts);
    }

    private static void draw(GuiGraphics graphics, Earned earned, int x, int y, int alpha) {
        CosmeticBadges.draw(graphics, earned.codePoint, earned.rgb, x, y, alpha);
    }

    private void glint(GuiGraphics graphics, Font font, FormattedCharSequence text, int x, int y, int alpha) {
        if (nameTo == 0) {
            return;
        }
        FormattedCharSequence before = sink -> text.accept(
                (index, style, codePoint) -> index >= nameFrom || sink.accept(index, style, codePoint));
        FormattedCharSequence name = sink -> text.accept(
                (index, style, codePoint) -> index < nameFrom || index >= nameTo || sink.accept(index, style, codePoint));
        NameGlint.draw(graphics, font, name, x + font.getSplitter().stringWidth(before), y, alpha);
    }

    @Override
    public int width(StringSplitter splitter) {
        return end(parts(splitter, at -> headShown));
    }

    @Override
    @Nullable
    public Style styleAt(StringSplitter splitter, int x) {
        for (Part part : parts(splitter, at -> headShown)) {
            if (x < part.x + part.width) {
                return part.picture != null ? part.style : splitter.componentStyleAtWidth(part.text, x - part.x);
            }
        }
        return null;
    }

    private static FormattedCharSequence colon(Style style) {
        return FormattedCharSequence.codepoint(':', style);
    }

    private static int end(List<Part> parts) {
        return parts.isEmpty() ? 0 : Mth.ceil(parts.getLast().x + parts.getLast().width);
    }

    private List<Part> parts(StringSplitter splitter, IntPredicate showHead) {
        List<Part> parts = new ArrayList<>();
        int from = 0;
        int x = 0;
        for (Inline inline : inlines) {
            // An emote can be part of a badge or reaction that already took its place.
            if (inline.from < from) {
                continue;
            }
            FormattedCharSequence before = slice(from, inline.from);
            float width = splitter.stringWidth(before);
            int at = Mth.ceil(x + width);
            Picture picture = inline.picture;
            ChatMedia.Frame frame = picture.emote == null ? null : frame(picture.emote);
            boolean available = switch (picture.kind) {
                case HEAD -> showHead.test(at);
                case REPLY, BADGE, EARNED, ICON, PILL, PLATE, COLON, GAP, MOVED, INDENT -> true;
                case EMOTE, REACTION -> frame != null;
            };
            if (!available) {
                continue;
            }
            if (inline.from > from) {
                parts.add(new Part(x, width, Style.EMPTY, before, null, null));
            }
            int advance = picture.advance(splitter, inline.style, frame);
            FormattedCharSequence name = null;
            if (picture.kind == Kind.PLATE) {
                FormattedCharSequence literal = slice(inline.from, inline.to);
                advance += Mth.ceil(splitter.stringWidth(literal));
                name = NamePlates.readable(literal, picture.plate);
            }
            parts.add(new Part(at, advance, inline.style, name, picture, frame));
            from = inline.to;
            x = at + advance;
        }
        if (from < codePoints.size()) {
            FormattedCharSequence rest = slice(from, codePoints.size());
            parts.add(new Part(x, splitter.stringWidth(rest), Style.EMPTY, rest, null, null));
        }
        return parts;
    }

    @Nullable
    private static ChatMedia.Frame frame(ChatTokens.Token emote) {
        String url = emote.image() == null ? EmoteCatalog.url(emote.name()) : emote.image();
        return url == null ? null : ChatMedia.get(url);
    }

    private FormattedCharSequence slice(int from, int to) {
        return sink -> {
            for (int i = from; i < to; i++) {
                if (!sink.accept(i, styles.get(i), codePoints.getInt(i))) {
                    return false;
                }
            }
            return true;
        };
    }

    // Resolves legacy color codes first, so splitting a run cannot drop the color it started with.
    private static final class Restyler implements FormattedText.StyledContentConsumer<Void> {
        private final Front front;
        @Nullable
        private final ChatTokens.Sender sender;
        private final List<Span> spans;
        private final List<ChatIcons.Spot> inserted;
        @Nullable
        private final ChatReply.Match reply;
        private final List<Link> links;
        private final List<InlineImages.Image> shown;
        private final boolean colors;
        private final StringSplitter splitter;
        private final Map<String, Mark> marks = new IdentityHashMap<>();
        private final List<FormattedText> runs = new ArrayList<>();
        private final StringBuilder run = new StringBuilder();
        private Style runStyle = Style.EMPTY;
        private Style senderStyle = Style.EMPTY;
        private boolean started;
        private int offset;
        private int nextSpan;
        private int nextIcon;
        private float reserved;

        private Restyler(Front front, @Nullable ChatTokens.Sender sender, List<Span> spans, List<ChatIcons.Spot> inserted,
                @Nullable ChatReply.Match reply, List<Link> links, List<InlineImages.Image> shown, boolean colors,
                StringSplitter splitter) {
            this.front = front;
            this.sender = sender;
            this.spans = spans;
            this.inserted = inserted;
            this.reply = reply;
            this.links = links;
            this.shown = shown;
            this.colors = colors;
            this.splitter = splitter;
        }

        @Override
        public Optional<Void> accept(Style base, String text) {
            StringDecomposer.iterateFormatted(text, base, (index, style, codePoint) -> {
                add(offset + index, colors ? style : base, codePoint);
                return true;
            });
            offset += text.length();
            return Optional.empty();
        }

        private void add(int index, Style original, int codePoint) {
            if (shown.stream().anyMatch(image -> image.replaces(index))) {
                return;
            }
            Style style = original.getClickEvent() == null ? linked(index, original) : original;
            if (reply != null && index >= reply.start() && index < reply.bodyStart()) {
                style = style.withColor(QUOTE);
            }
            while (nextSpan < spans.size() && index >= spans.get(nextSpan).end) {
                nextSpan++;
                reserved = 0;
            }
            Span span = nextSpan < spans.size() && index >= spans.get(nextSpan).start ? spans.get(nextSpan) : null;
            // The last character, because the name of a Discord user can start with a badge.
            if (isName(sender, index)) {
                senderStyle = style;
            }
            List<Picture> leading = !started && index >= front.start ? front.pictures : List.of();
            started |= index >= front.start;
            // Goes to the next character that is still there, when a removed image or color code was in its place.
            String icon = null;
            while (nextIcon < inserted.size() && index >= inserted.get(nextIcon).start()) {
                icon = inserted.get(nextIcon++).icon();
            }
            if (span == null && leading.isEmpty() && icon == null) {
                append(style, codePoint);
            } else {
                boolean breakable = span == null || span.picture.kind == Kind.GAP;
                append(mark(span, leading, icon, index, style, codePoint),
                        codePoint == ' ' && !breakable ? UNBREAKABLE_SPACE : codePoint);
            }
        }

        // ClientLanguage merges adjacent equal styles. Give each mark a distinct value
        // and look it up by identity so server-provided insertions cannot claim it.
        private Style mark(@Nullable Span span, List<Picture> leading, @Nullable String icon, int index, Style style, int codePoint) {
            String id = "betterui:mark" + marks.size();
            float width = (leading.isEmpty() ? 0 : front.width(splitter)) + (icon == null ? 0 : ChatIcons.ADVANCE)
                    + width(span, index, style, codePoint);
            marks.put(id, new Mark(span, leading, icon, codePoint, style, width));
            return style.withInsertion(id);
        }

        // A badge or pill is as wide as its first character, so no line breaks inside it; other pictures widen their last one.
        private float width(@Nullable Span span, int index, Style style, int codePoint) {
            float literal = splitter.stringWidth(FormattedCharSequence.codepoint(codePoint, style));
            if (span == null) {
                return literal;
            }
            // Comes on top of the maximum width, like the indent of a continued line.
            if (span.picture.kind == Kind.INDENT) {
                return 0;
            }
            int advance = span.picture.reserved(splitter, style);
            if (span.picture.kind == Kind.PLATE) {
                return index == span.end - 1 ? literal + advance : literal;
            }
            float width = switch (span.picture.kind) {
                case REPLY, COLON, GAP, MOVED -> 0;
                case BADGE, EARNED, ICON, PILL -> reserved == 0 ? advance : 0;
                default -> literal;
            };
            reserved += width;
            return index == span.end - 1 ? width + Math.max(0, advance - reserved) : width;
        }

        private void append(Style style, int codePoint) {
            if (!style.equals(runStyle) || style.getInsertion() != runStyle.getInsertion()) {
                flush();
                runStyle = style;
            }
            run.appendCodePoint(codePoint);
        }

        private Style linked(int index, Style style) {
            for (Link link : links) {
                if (index >= link.start && index < link.end) {
                    return style.withClickEvent(link.click);
                }
            }
            return style;
        }

        private void flush() {
            if (!run.isEmpty()) {
                runs.add(FormattedText.of(run.toString(), runStyle));
                run.setLength(0);
            }
        }

        private FormattedText finish() {
            flush();
            return FormattedText.composite(runs);
        }
    }
}
