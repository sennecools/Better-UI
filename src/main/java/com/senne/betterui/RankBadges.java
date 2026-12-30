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
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import org.jetbrains.annotations.Nullable;

/** Finds the rank labels and wardrobe titles in a text and the gradient to draw each one on. */
final class RankBadges {
    static final int LOGO = 8;
    private static final int TITLE_PADDING = 8;
    /** The icon tile in front of a rank and the space behind it. */
    static final int TILE_ADVANCE = 9;
    static final int RIBBON_TAIL = 5;
    // How far rounding can put the colors of three letters in a row out of step.
    private static final int ROUNDING = 2;
    private static final Map<String, Title> TITLES = Arrays.stream(Title.values())
            .collect(Collectors.toUnmodifiableMap(title -> title.text, title -> title));
    private static final String ANY_TITLE = String.join("|", TITLES.keySet());
    // Better-Leveling puts a space behind a title.
    private static final Pattern LABEL = Pattern.compile("\\[(?<rank>[A-Za-z0-9 +_-]+)]|(?<![\\p{L}\\p{N}_])(?<title>"
            + ANY_TITLE + ")(?= )");
    private static final Pattern UNKNOWN = Pattern.compile("[A-Za-z](?:[A-Za-z0-9 +_-]{0,14}[A-Za-z0-9+_-])?");
    private static final Pattern BEFORE_PREFIX = Pattern.compile("(?:\\[[^\\[\\]\\n]*]|[^\\p{L}\\[\\]\\n])*+");
    // A lowercase word behind the name makes it a sentence, such as a server tag in front of "senne1009 joined the game".
    private static final Pattern PREFIXED_NAME = Pattern.compile(" *+(?:(?:" + ANY_TITLE
            + ") |[^\\p{L}\\p{N}_\\[\\]<>:\\n])*(?<name>\\w{2,16})(?![\\p{L}\\p{N}_])(?! +\\p{Ll})");
    private static final int PLAIN_FROM = 0x5A6478;
    private static final int PLAIN_TO = 0x737D91;
    /** Whether a player of that name is on the server. */
    static Predicate<String> online = RankBadges::isListed;
    private static final Map<String, Rank> RANKS = new HashMap<>();

    static {
        for (Rank rank : Rank.values()) {
            RANKS.put(rank.name().toLowerCase(Locale.ROOT), rank);
            for (String alias : rank.aliases) {
                RANKS.put(alias, rank);
            }
        }
    }

    /** The outline of a label plate, which says the tier of a rank, and the space beside its label. */
    enum Shape {
        BOX(2), POINTED(5), SLANTED(6), RIBBON(3);

        final int padding;

        Shape(int padding) {
            this.padding = padding;
        }
    }

    /** The two hard tones of a rank from left to right, its letter shadow, its rim or 0, and the five rows of its icon. */
    record Art(int lightFrom, int lightTo, int darkFrom, int darkTo, int shadow, int rim, String icon) {
        Art(int light, int dark, int shadow, int rim, String icon) {
            this(light, light, dark, dark, shadow, rim, icon);
        }
    }

    /** The constant names are the labels; the colors are used when the text has no gradient of its own. */
    private enum Rank {
        OWNER(Shape.RIBBON, 0xD6409F, 0x7C5CFF, new Art(0xFF4F7B, 0xFFA02E, 0xE01F5A, 0xF0701A, 0x8F1040, 0xFFF08A,
                "#.#.# #.#.# ##### ##### .....")),
        ADMIN(Shape.BOX, 0xD92D45, 0xDB5F1F, new Art(0xFF6F61, 0xEC2F42, 0x99122F, 0,
                "##### ##### ##### .###. ..#..")),
        MOD(Shape.BOX, 0x1F83C9, 0x6460F0, new Art(0x3FE3FF, 0x12A0EA, 0x0B569C, 0,
                "##### ##### ..#.. ..#.. ..#.."), "moderator"),
        INFERIUM(Shape.BOX, 0x2C8A56, 0x3A9470, new Art(0x38E0A0, 0x14A87C, 0x0A6250, 0,
                "..... ..#.. .###. ..#.. .....")),
        PRUDENTIUM(Shape.BOX, 0x5EDB55, 0xC7F55A, new Art(0xB6F53A, 0x5CC822, 0x22801F, 0,
                "..#.. .###. .###. .###. ..#..")),
        TERTIUM(Shape.BOX, 0xE0B53B, 0xFFE06A, new Art(0xFFD23A, 0xF79A0C, 0xB05204, 0xFFF3A8,
                "..#.. .###. ##### .###. ..#..")),
        IMPERIUM(Shape.POINTED, 0x2F6FED, 0x6D4AEF, new Art(0x5CC4FF, 0x2B78FF, 0x173DBD, 0xD8F3FF,
                "..#.. .#.#. #...# .#.#. ..#..")),
        SUPREMIUM(Shape.SLANTED, 0xDC5A1B, 0xE02F70, new Art(0xFFA03A, 0xFF5B88, 0xFA6416, 0xEE2A72, 0xA3124C, 0xFFE9B8,
                "#.#.# .###. ##### .###. #.#.#")),
        INSANIUM(Shape.RIBBON, 0xD92F78, 0x6B45E8, new Art(0xFF62D8, 0xA596FF, 0xE63CC4, 0x745CFF, 0x5A1CC0, 0xFFDCF8,
                "..#.. ..#.. ##### .###. .#.#.")),
        VIP(0x0B8F83, 0x1C84C6),
        ATM10(0x7A3FE0, 0xC23AC0, "all the mods 10"),
        MONS(0xD63A3A, 0x9B3FC4, "all the mons"),
        DISCORD(0x5865F2, 0x7A58EE);

        private static final Set<Rank> ICONS = EnumSet.of(ATM10, MONS, DISCORD);

        private final Shape shape;
        private final int from;
        private final int to;
        private final @Nullable Art art;
        private final String[] aliases;

        Rank(int from, int to, String... aliases) {
            this(Shape.BOX, from, to, null, aliases);
        }

        Rank(Shape shape, int from, int to, @Nullable Art art, String... aliases) {
            this.shape = shape;
            this.from = from;
            this.to = to;
            this.art = art;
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

    /** Every rank label and title that lies completely between the UTF-16 offsets {@code from} and {@code to}, in order. */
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
        if (rank == null && !prefixes(text.getString(), label)) {
            return null;
        }
        List<Style> styles = styles(text, label.start(), label.end());
        String name = rank == null ? label.group("rank").toUpperCase(Locale.ROOT) : rank.name();
        int[] stops = rank == null ? stops(styles, PLAIN_FROM, PLAIN_TO) : stops(styles, rank.from, rank.to);
        return new Badge(name, label.start(), label.end(), stops, styles.get(1), rank == null ? null : rank.icon(), false,
                rank == null ? Shape.BOX : rank.shape);
    }

    // Only a player's name behind it tells a rank outside the list from a server tag or other brackets.
    private static boolean prefixes(String text, Matcher label) {
        if (!UNKNOWN.matcher(label.group("rank")).matches()
                || !BEFORE_PREFIX.matcher(text).region(text.lastIndexOf('\n', label.start()) + 1, label.start()).matches()) {
            return false;
        }
        Matcher name = PREFIXED_NAME.matcher(text).region(label.end(), text.length());
        return name.lookingAt() && online.test(name.group("name"));
    }

    private static boolean isListed(String name) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientPacketListener connection = minecraft == null ? null : minecraft.getConnection();
        return connection != null && connection.getPlayerInfo(name) != null;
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
                letters.getFirst(), null, true, Shape.BOX);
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

    /** The fixed look of a rank, or null for a badge that is drawn plain, as a title or as a logo. */
    static @Nullable Art art(Badge badge) {
        if (badge.title() || badge.icon() != null) {
            return null;
        }
        Rank rank = RANKS.get(badge.label().toLowerCase(Locale.ROOT));
        return rank == null ? null : rank.art;
    }

    /** The whole pixels that a badge takes up, without the shadow to its right. */
    static int width(Badge badge) {
        if (badge.icon() != null) {
            return LOGO;
        }
        int label = BadgeFont.width(badge.label());
        if (badge.title()) {
            return TITLE_PADDING + label;
        }
        int body = label + 2 * badge.shape().padding;
        if (art(badge) == null) {
            return body;
        }
        return TILE_ADVANCE + body + (badge.shape() == Shape.RIBBON ? 2 * RIBBON_TAIL : 0);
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

    private static int[] stops(List<Style> styles, int from, int to) {
        List<Style> letters = styles.subList(1, styles.size() - 1);
        if (!varied(letters)) {
            return new int[] {from, to};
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
    record Badge(String label, int start, int end, int[] stops, Style style, @Nullable String icon, boolean title, Shape shape) {
    }
}
