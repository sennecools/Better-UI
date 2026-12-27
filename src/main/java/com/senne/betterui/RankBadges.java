package com.senne.betterui;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import net.minecraft.client.StringSplitter;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

/** Finds the known rank labels and wardrobe titles in a text and the gradient to draw each one on. */
final class RankBadges {
    private static final int ICON_WIDTH = 8;
    private static final int TEXT_PADDING = 4;
    /** The size of a modern label next to the text around it. */
    static final float LABEL_SCALE = 0.75F;
    // How far rounding can put the colors of three letters in a row out of step.
    private static final int ROUNDING = 2;
    private static final Map<String, Title> TITLES = Arrays.stream(Title.values())
            .collect(Collectors.toUnmodifiableMap(title -> title.text, title -> title));
    // Better-Leveling puts a space behind a title.
    private static final Pattern LABEL = Pattern.compile("\\[(?<rank>[A-Za-z0-9 ]+)]|(?<![\\p{L}\\p{N}_])(?<title>"
            + String.join("|", TITLES.keySet()) + ")(?= )");
    private static final Map<String, Rank> RANKS = new HashMap<>();

    static {
        for (Rank rank : Rank.values()) {
            RANKS.put(rank.name().toLowerCase(Locale.ROOT), rank);
            for (String alias : rank.aliases) {
                RANKS.put(alias, rank);
            }
        }
    }

    /** The constant names are the labels; the colors are used when the text has no gradient of its own. */
    private enum Rank {
        OWNER(0xD6409F, 0x7C5CFF),
        ADMIN(0xD92D45, 0xDB5F1F),
        MOD(0x1F83C9, 0x6460F0, "moderator"),
        INFERIUM(0x2C8A56, 0x3A9470),
        PRUDENTIUM(0x5EDB55, 0xC7F55A),
        TERTIUM(0xE0B53B, 0xFFE06A),
        IMPERIUM(0x2F6FED, 0x6D4AEF),
        SUPREMIUM(0xDC5A1B, 0xE02F70),
        INSANIUM(0xD92F78, 0x6B45E8),
        VIP(0x0B8F83, 0x1C84C6),
        ATM10(0x7A3FE0, 0xC23AC0, "all the mods 10"),
        MONS(0xD63A3A, 0x9B3FC4, "all the mons"),
        DISCORD(0x5865F2, 0x7A58EE);

        private static final Set<Rank> ICONS = EnumSet.of(ATM10, MONS, DISCORD);

        private final int from;
        private final int to;
        private final String[] aliases;

        Rank(int from, int to, String... aliases) {
            this.from = from;
            this.to = to;
            this.aliases = aliases;
        }

        private @Nullable String icon() {
            return ICONS.contains(this) ? name().toLowerCase(Locale.ROOT) : null;
        }
    }

    /** Darker takes on the wardrobe colors, which are too light to go behind white letters. */
    private enum Title {
        MYTHIC("Mythic", 0xDB3B3B, 0xC07A00),
        CHAMPION("Champion", 0xC26A00, 0xA38600),
        LEGEND("Legend", 0xC83CC8, 0x5058E6),
        VETERAN("Veteran", 0x0C8C9C, 0x2A7FC0),
        ADVENTURER("Adventurer", 0x23933A, 0x5F9414),
        NOVICE("Novice", 0x6E6E6E, 0x8A8A8A),
        WANDERER("Wanderer", 0x5F6F86, 0x8190A3),
        BUILDER("Builder", 0x9C5E26, 0xC07838),
        TAMER("Tamer", 0x3C8A5A, 0x6A9450),
        UNBROKEN("Unbroken", 0x6C7FA8, 0x4A64D0),
        SNACK_ENTHUSIAST("Snack Enthusiast", 0xB8651B, 0xC4742E),
        NIGHT_OWL("Night Owl", 0x4B5BC8, 0x6A78DC),
        PROBABLY_LOST("Probably Lost", 0x7A6A63, 0x95857D),
        CREEPER_HUGGER("Creeper Hugger", 0x2E8B32, 0x5C9A12),
        GRAVEL_MAGNET("Gravel Magnet", 0x5C6062, 0x868A8C),
        PROFESSIONALLY_AFK("Professionally AFK", 0x2F7FC4, 0x9A55AA),
        DRAGON_WHISPERER("Dragon Whisperer", 0x9A1BDB, 0xD13C98),
        VOIDWALKER("Voidwalker", 0x6B48D8, 0x1F8A5E),
        STARFORGED("Starforged", 0xA88418, 0xD62F59),
        THE_ETERNAL("The Eternal", 0x9A7400, 0xB38600);

        private final String text;
        private final int from;
        private final int to;

        Title(String text, int from, int to) {
            this.text = text;
            this.from = from;
            this.to = to;
        }
    }

    private RankBadges() {
    }

    /** Every known label that lies completely between the UTF-16 offsets {@code from} and {@code to}, in order. */
    static List<Badge> find(Component text, int from, int to) {
        List<Badge> badges = new ArrayList<>();
        // Transparent, so a title at the edge of the range still sees the characters around it.
        Matcher label = LABEL.matcher(text.getString()).region(from, to).useTransparentBounds(true);
        while (label.find()) {
            Badge badge = label.group("title") == null ? rank(text, label) : title(text, label);
            if (badge != null) {
                badges.add(badge);
            }
        }
        return badges;
    }

    private static @Nullable Badge rank(Component text, Matcher label) {
        Rank rank = RANKS.get(label.group("rank").toLowerCase(Locale.ROOT));
        if (rank == null) {
            return null;
        }
        List<Style> styles = styles(text, label.start(), label.end());
        return new Badge(rank.name(), label.start(), label.end(), stops(styles, rank), styles.get(1), rank.icon(), false);
    }

    private static @Nullable Badge title(Component text, Matcher label) {
        Title title = TITLES.get(label.group("title"));
        List<Style> styles = styles(text, label.start(), label.end() + 1);
        List<Style> letters = IntStream.range(0, title.text.length()).filter(index -> title.text.charAt(index) != ' ')
                .mapToObj(styles::get).toList();
        // The insertion of a player's name is that name, so this is a player who is called like a title.
        if (!standsOut(letters, styles.getLast()) || title.text.equals(letters.getFirst().getInsertion())) {
            return null;
        }
        return new Badge(title.text.toUpperCase(Locale.ROOT), label.start(), label.end(), new int[] {title.from, title.to},
                letters.getFirst(), null, true);
    }

    // A title has colors of its own, unlike the same word in a sentence.
    private static boolean standsOut(List<Style> letters, Style space) {
        return letters.stream().allMatch(style -> style.getColor() != null)
                && (varied(letters) ? !runsOn(letters, space) : !letters.getLast().getColor().equals(space.getColor()));
    }

    /** Whether the space takes the next step of the gradient, which then colors a whole sentence. */
    private static boolean runsOn(List<Style> letters, Style space) {
        TextColor last = letters.getLast().getColor();
        if (space.getColor() == null || space.getColor().equals(last)) {
            return false;
        }
        int before = letters.get(letters.size() - 2).getColor().getValue();
        return IntStream.of(16, 8, 0).allMatch(shift -> Math.abs(channel(space.getColor().getValue(), shift)
                - 2 * channel(last.getValue(), shift) + channel(before, shift)) <= ROUNDING);
    }

    private static int channel(int color, int shift) {
        return color >> shift & 0xFF;
    }

    static boolean modern() {
        return ChatConfig.modern();
    }

    /** The whole pixels that a badge takes up, for the splitter of the font that it is drawn with. */
    static int width(StringSplitter splitter, Badge badge) {
        if (badge.icon() != null) {
            return ICON_WIDTH;
        }
        return TEXT_PADDING + (modern() ? Mth.ceil(labelWidth(splitter, badge)) : BadgeFont.width(badge.label()));
    }

    static float labelWidth(StringSplitter splitter, Badge badge) {
        return splitter.stringWidth(badge.label()) * LABEL_SCALE;
    }

    private static List<Style> styles(Component text, int from, int to) {
        List<Style> styles = new ArrayList<>();
        int[] end = {0};
        text.visit((style, part) -> {
            int start = end[0];
            end[0] += part.length();
            for (int index = Math.max(start, from); index < Math.min(end[0], to); index++) {
                styles.add(style);
            }
            return end[0] < to ? Optional.empty() : FormattedText.STOP_ITERATION;
        }, Style.EMPTY);
        return styles;
    }

    private static int[] stops(List<Style> styles, Rank rank) {
        List<Style> letters = styles.subList(1, styles.size() - 1);
        if (!varied(letters)) {
            return new int[] {rank.from, rank.to};
        }
        Style close = styles.getLast();
        // Better-TabList colors the brackets too, but the last color also runs on into a bracket behind the gradient.
        boolean bracketsIncluded = varied(List.of(styles.getFirst(), close)) && varied(List.of(letters.getLast(), close));
        return colors(bracketsIncluded ? styles : letters);
    }

    private static int[] colors(List<Style> styles) {
        return styles.stream().map(Style::getColor).filter(Objects::nonNull).mapToInt(TextColor::getValue).toArray();
    }

    private static boolean varied(List<Style> styles) {
        return Arrays.stream(colors(styles)).distinct().count() > 1;
    }

    /** A label with its UTF-16 offsets, {@code 0xRRGGBB} stops, first letter's style and, when it is drawn as one, its icon. */
    record Badge(String label, int start, int end, int[] stops, Style style, @Nullable String icon, boolean title) {
    }
}
