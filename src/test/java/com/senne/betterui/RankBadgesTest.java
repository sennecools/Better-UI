package com.senne.betterui;

import com.senne.betterui.BadgeRenderer.Look;
import com.senne.betterui.RankBadges.Badge;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RankBadgesTest {
    private static final List<String> RANKS = List.of("Owner", "Admin", "Mod", "Inferium", "Prudentium", "Tertium",
            "Imperium", "Supremium", "Insanium", "VIP", "ATM10", "Mons", "Discord");
    private static final Set<String> LIGHT_RANKS = Set.of("Prudentium", "Tertium");
    private static final List<String> TITLES = List.of("Mythic", "Champion", "Legend", "Veteran", "Adventurer", "Novice",
            "Wanderer", "Builder", "Tamer", "Unbroken", "Snack Enthusiast", "Night Owl", "Probably Lost", "Creeper Hugger",
            "Gravel Magnet", "Professionally AFK", "Dragon Whisperer", "Voidwalker", "Starforged", "The Eternal");
    private static final List<String> ICONS = List.of("✦", "☽", "♛", "❂", "♫", "☀", "❤", "❄", "⚔", "⛏", "⚡", "☠", "☯", "🔱");

    @TempDir
    Path directory;

    private ChatConfig.Values original;
    private final Predicate<String> online = RankBadges.online;

    @BeforeEach
    void useTheOriginalLook() {
        original = ChatConfig.current();
        ChatConfig.set(directory.resolve("legacy.json"), ChatConfig.DEFAULTS.withStyle(UiStyle.MINECRAFT_PLUS));
    }

    @AfterEach
    void restoreConfig() {
        RankBadges.online = online;
        ChatConfig.set(directory.resolve("restore.json"), original);
    }

    @ParameterizedTest
    @CsvSource({
        "[Owner], OWNER",
        "[Admin], ADMIN",
        "[Mod], MOD",
        "[Moderator], MOD",
        "[Inferium], INFERIUM",
        "[Prudentium], PRUDENTIUM",
        "[Tertium], TERTIUM",
        "[Imperium], IMPERIUM",
        "[Supremium], SUPREMIUM",
        "[Insanium], INSANIUM",
        "[VIP], VIP",
        "[ATM10], ATM10",
        "[All The Mods 10], ATM10",
        "[Mons], MONS",
        "[All The Mons], MONS",
        "[Discord], DISCORD"
    })
    void knownLabelsMatchInAnyCase(String text, String label) {
        for (String variant : List.of(text, text.toLowerCase(Locale.ROOT), text.toUpperCase(Locale.ROOT))) {
            Badge badge = only(Component.literal(variant));
            assertEquals(label, badge.label(), variant);
            assertEquals(0, badge.start(), variant);
            assertEquals(variant.length(), badge.end(), variant);
        }
    }

    @Test
    void theSystemLanguageDoesNotChangeTheLetters() {
        Locale before = Locale.getDefault();
        try {
            Locale.setDefault(Locale.of("tr", "TR"));
            assertEquals("ADMIN", only(Component.literal("[ADMIN]")).label());
            assertEquals("INFERIUM", only(Component.literal("[inferium]")).label());
        } finally {
            Locale.setDefault(before);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "",
        "[]",
        "[random]",
        "[AFK]",
        "[12:34]",
        "Owner",
        "Owner]",
        "[Owner",
        "(Owner)",
        "<Owner>",
        "{Owner}",
        "[Owners]",
        "[Co-Owner]",
        "[ Owner ]",
        "[Owner ]",
        "[Own\ner]",
        "[Öwner]",
        "[Adm\u0131n]",
        "[ＶＩＰ]",
        "[Modder]",
        "[VIP+]",
        "[ATM 10]",
        "[ATM9]",
        "[All The Mods]",
        "[All The Mods 9]",
        "[AllTheMons]",
        "[All  The  Mons]",
        "[All\u00A0The\u00A0Mons]"
    })
    void otherTextIsLeftAlone(String text) {
        assertEquals(List.of(), find(Component.literal(text)));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "[Helper] senne1009: hi",
        "<[Helper] senne1009> hi",
        "[Helper] senne1009",
        "[Helper] senne1009 #AFK",
        "[Helper] senne1009  240h",
        "[Helper] \u265B senne1009: hi",
        "[Helper] Champion senne1009: hi",
        "[12:34] [ATM10] \u2605128 [Helper] senne1009: hi",
        "[SkyBlock] [Helper] senne1009: hi",
        "Reply: hey\n[Helper] senne1009: hi"
    })
    void anUnknownRankInFrontOfAPlayerIsAPlainBadge(String text) {
        RankBadges.online = "senne1009"::equals;
        List<Badge> badges = find(Component.literal(text)).stream().filter(badge -> badge.label().equals("HELPER")).toList();
        assertEquals(List.of("[Helper]"), slices(text, badges));
        Badge badge = badges.getFirst();
        assertNull(badge.icon());
        assertNull(RankBadges.art(badge));
        assertEquals(RankBadges.Shape.BOX, badge.shape());
        assertEquals(BadgeFont.width("HELPER") + 4, RankBadges.width(badge));
        assertArrayEquals(new int[] {0x5A6478, 0x737D91}, badge.stops());
        assertTrue(BadgeFont.covers(badge.label()));
    }

    @Test
    void anUnknownRankKeepsItsOwnSignsAndGradient() {
        RankBadges.online = name -> true;
        assertEquals("VIP+", only(Component.literal("[VIP+] senne1009: hi")).label());
        assertEquals("CO-OWNER", only(Component.literal("[Co-Owner] senne1009: hi")).label());
        MutableComponent line = Component.empty()
                .append(Component.literal("[He").withColor(0x112233))
                .append(Component.literal("lp]").withColor(0x445566))
                .append(" senne1009: hi");
        assertArrayEquals(new int[] {0x112233, 0x112233, 0x445566, 0x445566}, only(line).stops());
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "[Server] hello",
        "[BANK] Weekly interest: 5 coins",
        "[Waypoint] X: 10 Y: 64",
        "[LagWatch] Warning: low",
        "[SkyBlock] senne1009 joined the game",
        "[SkyBlock] senne1009 has made the advancement [Stone Age]",
        "senne1009: use [Helper] senne1009",
        "<senne1009> [random] senne1009",
        "[12:34] senne1009: hi",
        "[12] senne1009: hi",
        "[Helper]: senne1009",
        "[Helper]\nsenne1009: hi",
        "[seventeen letters] senne1009",
        "[Helper] nobody: hi",
        "[Helper] senne1009_the_2nd: hi"
    })
    void otherBracketsStayTextWhilePlayersAreOnline(String text) {
        RankBadges.online = "senne1009"::equals;
        assertEquals(List.of(), find(Component.literal(text)));
    }

    @Test
    void withoutAServerNoOneIsOnline() {
        assertEquals(List.of(), find(Component.literal("[Helper] senne1009: hi")));
    }

    @Test
    void severalLabelsKeepTheirOrderAndSkipUnknownOnes() {
        String text = "[ATM10] [random] [Owner][VIP] senne1009: hi";
        List<Badge> badges = find(Component.literal(text));
        assertEquals(List.of("ATM10", "OWNER", "VIP"), badges.stream().map(Badge::label).toList());
        assertEquals(List.of("[ATM10]", "[Owner]", "[VIP]"), slices(text, badges));
    }

    @Test
    void anUnfinishedBracketDoesNotHideTheNextLabel() {
        for (String text : List.of("[[Owner]]", "[random [Owner]", "[ [Owner] ]")) {
            assertEquals(List.of("[Owner]"), slices(text, find(Component.literal(text))), text);
        }
    }

    @Test
    void offsetsCountSurrogatePairsAsTwo() {
        String text = "😀[Owner] 🐉🐉 [VIP] 😀";
        Component message = Component.empty().append("😀").append(gradient("[Owner]", 0x000000, 0x101010, 0x202020, 0x303030,
                0x404040, 0x505050, 0x606060)).append(" 🐉").append("🐉 [V").append("IP] 😀");
        assertEquals(text, message.getString());
        List<Badge> badges = find(message);
        assertEquals(List.of("[Owner]", "[VIP]"), slices(text, badges));
        assertEquals(List.of(2, 15), badges.stream().map(Badge::start).toList());
        assertEquals(List.of(9, 20), badges.stream().map(Badge::end).toList());
        assertStops(badges.getFirst(), 0x000000, 0x101010, 0x202020, 0x303030, 0x404040, 0x505050, 0x606060);
    }

    @Test
    void onlyLabelsCompletelyInsideTheRangeCount() {
        Component text = Component.literal("[Owner] [VIP] hi");
        assertEquals(List.of("OWNER"), labels(text, 0, 7));
        assertEquals(List.of("OWNER"), labels(text, 0, 12));
        assertEquals(List.of("OWNER", "VIP"), labels(text, 0, 13));
        assertEquals(List.of("VIP"), labels(text, 1, 13));
        assertEquals(List.of(), labels(text, 0, 6));
        assertEquals(List.of(), labels(text, 0, 0));
        assertEquals(List.of(), labels(text, 16, 16));
        assertThrows(IndexOutOfBoundsException.class, () -> RankBadges.find(text, 0, 17));
    }

    @Test
    void theRangeDoesNotShiftTheOffsets() {
        Badge badge = RankBadges.find(Component.literal("[Owner] [VIP] hi"), 7, 16).getFirst();
        assertEquals(8, badge.start());
        assertEquals(13, badge.end());
    }

    @Test
    void aSuppliedGradientKeepsTheColorOfEveryLetter() {
        int[] colors = {0xFF0000, 0x123456, 0x00FF00, 0x654321, 0x0000FF};
        assertStops(only(Component.literal("[").append(gradient("Owner", colors)).append("]")), colors);
    }

    @Test
    void bracketsInOneColorAreNotPartOfTheGradient() {
        assertStops(only(gradient("[VIP]", 0x555555, 0xFF0000, 0x00FF00, 0x0000FF, 0x555555)), 0xFF0000, 0x00FF00, 0x0000FF);
    }

    @Test
    void aSingleColoredBracketIsNotPartOfTheGradient() {
        Component letters = gradient("VIP", 0xFF0000, 0x00FF00, 0x0000FF);
        assertStops(only(Component.empty().append(colored("[", 0x555555)).append(letters).append("]")),
                0xFF0000, 0x00FF00, 0x0000FF);
        assertStops(only(Component.literal("[").append(letters).append(colored("]", 0x555555))),
                0xFF0000, 0x00FF00, 0x0000FF);
    }

    @Test
    void aClosingBracketThatInheritsTheLastColorIsNotPartOfTheGradient() {
        assertStops(only(ColoredText.parse("&8[<gradient:#000000:#646464>VIP</gradient>] &fsenne1009")),
                0x000000, 0x323232, 0x646464);
    }

    @Test
    void fiveDifferentSiblingsKeepAllFiveStops() {
        Badge badge = only(gradient("[VIP]", 0xF6A6D8, 0xDC9CE2, 0xC391EC, 0xA987F5, 0x8F7CFF));
        assertStops(badge, 0xF6A6D8, 0xDC9CE2, 0xC391EC, 0xA987F5, 0x8F7CFF);
        assertEquals(Style.EMPTY.withColor(0xDC9CE2), badge.style());
    }

    @Test
    void midpointsOfALongerGradientSurvive() {
        Badge badge = only(ColoredText.parse("&8[<gradient:#000000:#646464:#000000>owner</gradient>&8] &fsenne1009"));
        assertStops(badge, 0x000000, 0x323232, 0x646464, 0x323232, 0x000000);
    }

    @Test
    void betterTabListGradientsKeepTheirExactEnds() {
        assertStops(only(ColoredText.parse("<gradient:#000000:#646464>[VIP]</gradient> &fsenne1009")),
                0x000000, 0x191919, 0x323232, 0x4B4B4B, 0x646464);
        for (String rank : RANKS) {
            int[] stops = only(ColoredText.parse("<gradient:#F6A6D8:#8F7CFF>[" + rank + "]</gradient> &fsenne1009")).stops();
            assertEquals(rank.length() + 2, stops.length, rank);
            assertEquals(0xF6A6D8, stops[0], rank);
            assertEquals(0x8F7CFF, stops[stops.length - 1], rank);
        }
    }

    @Test
    void longNamesKeepEveryStopOfTheirGradient() {
        Badge badge = only(ColoredText.parse("[<gradient:#000000:#0E0E0E>All The Mods 10</gradient>]"));
        assertEquals("ATM10", badge.label());
        assertStops(badge, 0x000000, 0x010101, 0x020202, 0x030303, 0x040404, 0x050505, 0x060606, 0x070707, 0x080808,
                0x090909, 0x0A0A0A, 0x0B0B0B, 0x0C0C0C, 0x0D0D0D, 0x0E0E0E);
    }

    @Test
    void repeatedColorsKeepTheirPosition() {
        Badge badge = only(Component.literal("[").append(colored("Ow", 0xFF0000)).append(colored("ner", 0x0000FF)).append("]"));
        assertStops(badge, 0xFF0000, 0xFF0000, 0x0000FF, 0x0000FF, 0x0000FF);
    }

    @Test
    void nestedLettersInheritTheColorOfTheirParent() {
        Component nested = colored("[V", 0xFF0000).append(Component.literal("I").withStyle(ChatFormatting.BOLD))
                .append(colored("P", 0x0000FF)).append("]");
        assertStops(only(nested), 0xFF0000, 0xFF0000, 0x0000FF);
    }

    @Test
    void namedColorsCountAsStops() {
        Component text = Component.literal("[").append(Component.literal("V").withStyle(ChatFormatting.GOLD))
                .append(Component.literal("IP").withStyle(ChatFormatting.RED)).append("]");
        assertStops(only(text), 0xFFAA00, 0xFF5555, 0xFF5555);
    }

    @Test
    void everyLabelReadsItsOwnGradient() {
        List<Badge> badges = find(ColoredText.parse(
                "[<gradient:#000000:#020202>VIP</gradient>] [<gradient:#101010:#121212>Mod</gradient>] [Admin]"));
        assertStops(badges.get(0), 0x000000, 0x010101, 0x020202);
        assertStops(badges.get(1), 0x101010, 0x111111, 0x121212);
        assertArrayEquals(defaults("Admin"), badges.get(2).stops());
    }

    @Test
    void textWithoutAGradientGetsTheDefaults() {
        int[] defaults = defaults("Owner");
        for (Component text : List.of(
                Component.literal("[OWNER]"),
                colored("[Owner]", 0xFF5555),
                Component.literal("[").append(colored("Owner", 0xFF5555)).append("]"),
                Component.literal("[").append(colored("Own", 0xFF5555)).append(colored("er", 0xFF5555)).append("]"),
                colored("[", 0x00FF00).append(colored("Owner", 0xFF5555)).append(colored("]", 0x0000FF)),
                Component.empty().append(colored("[", 0x00FF00)).append("Owner").append(colored("]", 0x0000FF)))) {
            assertArrayEquals(defaults, only(text).stops(), text.toString());
        }
    }

    @Test
    void everyRankHasItsOwnDefaultGradient() {
        Set<List<Integer>> gradients = new HashSet<>();
        for (String rank : RANKS) {
            int[] stops = defaults(rank);
            assertEquals(2, stops.length, rank);
            assertNotEquals(stops[0], stops[1], rank);
            assertTrue(gradients.add(List.of(stops[0], stops[1])), rank);
        }
        for (String title : TITLES) {
            int[] stops = titleStops(title);
            assertEquals(2, stops.length, title);
            assertNotEquals(stops[0], stops[1], title);
            assertTrue(gradients.add(List.of(stops[0], stops[1])), title);
        }
        assertArrayEquals(defaults("Mod"), defaults("Moderator"));
        assertArrayEquals(defaults("ATM10"), defaults("All The Mods 10"));
        assertArrayEquals(defaults("Mons"), defaults("All The Mons"));
    }

    @Test
    void whiteLabelsAreReadableOnEveryDefaultThatIsNotLight() {
        Map<String, int[]> gradients = new HashMap<>();
        RANKS.forEach(rank -> gradients.put(rank, defaults(rank)));
        TITLES.forEach(title -> gradients.put(title, titleStops(title)));
        gradients.keySet().removeAll(LIGHT_RANKS);
        gradients.forEach((label, stops) -> {
            for (int stop : stops) {
                double contrast = contrast(Look.WHITE, stop);
                assertTrue(contrast >= 3, () -> label + " " + Integer.toHexString(stop) + " " + contrast);
            }
        });
    }

    @ParameterizedTest
    @CsvSource({"Prudentium, 5EDB55, C7F55A", "Tertium, E0B53B, FFE06A"})
    void lightRanksWithoutAGradientLookLikeOnTheServer(String rank, String from, String to) {
        String tag = "[" + rank + "]";
        for (Component text : List.of(Component.literal(tag), colored(tag, 0x55FFFF),
                ColoredText.parse("<gradient:#" + from + ":#" + to + ">" + tag + "</gradient> senne1009"))) {
            Badge badge = only(text);
            assertEquals(Integer.parseInt(from, 16), badge.stops()[0], text.toString());
            assertEquals(Integer.parseInt(to, 16), badge.stops()[badge.stops().length - 1], text.toString());
            assertEquals(0xD1D1D1, Look.of(badge).body(), text.toString());
        }
    }

    @Test
    void changingTheStopsOfOneBadgeLeavesTheDefaultsAlone() {
        int[] expected = defaults("Owner");
        defaults("Owner")[0] = 0;
        assertArrayEquals(expected, defaults("Owner"));
        int[] title = titleStops("Mythic");
        titleStops("Mythic")[0] = 0;
        assertArrayEquals(title, titleStops("Mythic"));
    }

    @Test
    void theStyleIsThatOfTheFirstLetter() {
        Style bracket = Style.EMPTY.withColor(0x00FF00).withInsertion("bracket");
        Style first = Style.EMPTY.withColor(0xFF0000).withBold(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/rank"));
        Component text = Component.empty().append(Component.literal("[").setStyle(bracket))
                .append(Component.literal("O").setStyle(first)).append(colored("wner", 0x0000FF))
                .append(Component.literal("]").setStyle(bracket));
        assertEquals(first, only(text).style());
        assertEquals(Style.EMPTY, only(Component.literal("[Owner]")).style());
    }

    @ParameterizedTest
    @CsvSource({
        "[ATM10], atm10",
        "[All The Mods 10], atm10",
        "[Mons], mons",
        "[All The Mons], mons",
        "[Discord], discord"
    })
    void serversAreIconsOfOneWidth(String text, String icon) {
        for (String variant : List.of(text, text.toLowerCase(Locale.ROOT), text.toUpperCase(Locale.ROOT))) {
            Badge badge = only(Component.literal(variant));
            assertEquals(icon, badge.icon(), variant);
            assertFalse(badge.title(), variant);
            assertEquals(8, width(badge), variant);
        }
    }

    // The padding holds the icon tile, both sides of the plate and the ribbon tails.
    @ParameterizedTest
    @CsvSource({"[Owner], OWNER, RIBBON, 25", "[Insanium], INSANIUM, RIBBON, 25", "[Imperium], IMPERIUM, POINTED, 19",
        "[Supremium], SUPREMIUM, SLANTED, 21", "[Moderator], MOD, BOX, 13", "[Admin], ADMIN, BOX, 13",
        "[Inferium], INFERIUM, BOX, 13", "[Prudentium], PRUDENTIUM, BOX, 13", "[Tertium], TERTIUM, BOX, 13", "[vip], VIP, BOX, 4"})
    void ranksHaveTheShapeOfTheirTierAroundTheirShortLabel(String text, String label, RankBadges.Shape shape, int padding) {
        Badge badge = only(Component.literal(text).withStyle(ChatFormatting.BOLD));
        assertNull(badge.icon());
        assertFalse(badge.title());
        assertEquals(shape, badge.shape());
        assertEquals(BadgeFont.width(label) + padding, width(badge));
    }

    @ParameterizedTest
    @CsvSource({
        "Mythic, #FF5555:#FFAA00:#FFFF55",
        "Champion, #FFAA00:#FFFF55",
        "Legend, #FF55FF:#5555FF",
        "Veteran, #55FFFF:#55FFFF",
        "Adventurer, #55FF55:#55FF55",
        "Novice, #AAAAAA:#AAAAAA",
        "Wanderer, #C0C0C0:#C0C0C0",
        "Builder, #E0A060:#E0A060",
        "Tamer, #7FD17F:#7FD17F",
        "Unbroken, #E0EAFC:#7F9CF5",
        "Snack Enthusiast, #FFB86B:#FFB86B",
        "Night Owl, #8C9EFF:#8C9EFF",
        "Probably Lost, #D7CCC8:#D7CCC8",
        "Creeper Hugger, #4CAF50:#B2FF59",
        "Gravel Magnet, #9E9E9E:#E0E0E0",
        "Professionally AFK, #90CAF9:#CE93D8",
        "Dragon Whisperer, #B721FF:#FF6EC7",
        "Voidwalker, #7F5AF0:#2CB67D",
        "Starforged, #FFF6B7:#F6416C",
        "The Eternal, #FFD700:#FFFFFF:#FFD700"
    })
    void wardrobeTitlesMatchTheWayTheServerSendsThem(String title, String colors) {
        for (boolean crown : List.of(false, true)) {
            Component text = Component.literal("<").append(worn(crown, title, colors)).append("> hi");
            Badge badge = only(text);
            assertEquals(title.toUpperCase(Locale.ROOT), badge.label());
            assertEquals(List.of(title), slices(text.getString(), List.of(badge)));
            assertTrue(badge.title());
            assertNull(badge.icon());
            assertEquals(Integer.parseInt(colors.substring(1, 7), 16), badge.style().getColor().getValue());
            assertEquals(BadgeFont.width(badge.label()) + 8, width(badge));
        }
    }

    @Test
    void titlesAndRanksKeepTheirOrder() {
        Component text = ColoredText.parse("&8[ATM10] &#FFD700♛ <gradient:#FFAA00:#FFFF55>Champion</gradient> "
                + "<gradient:#FF4F93:#7E5CFF>[Insanium]</gradient> &fEfe");
        List<Badge> badges = find(text);
        assertEquals(List.of("ATM10", "CHAMPION", "INSANIUM"), badges.stream().map(Badge::label).toList());
        assertEquals(List.of("[ATM10]", "Champion", "[Insanium]"), slices(text.getString(), badges));
        assertEquals(List.of(false, true, false), badges.stream().map(Badge::title).toList());
    }

    @Test
    void aCrownWithoutATitleStaysText() {
        assertEquals(List.of(), find(colored("♛", 0xFFD700).append(" senne1009")));
        Component text = Component.empty().append(colored("♛", 0xFFD700)).append(" [Owner] senne1009");
        assertEquals(List.of("[Owner]"), slices(text.getString(), find(text)));
    }

    @Test
    void everyWardrobeBadgeStaysTextInFrontOfTheTitle() {
        for (String icon : ICONS) {
            for (String title : List.of("Mythic", "The Eternal")) {
                Component text = Component.empty().append(colored(icon, 0xFFD700)).append(" ").append(worn(false, title, "#FF5555:#FFFF55"));
                Badge badge = only(text);
                assertEquals(icon + " ", text.getString().substring(0, badge.start()), icon);
                assertEquals(List.of(title), slices(text.getString(), List.of(badge)), icon);
            }
        }
    }

    @Test
    void aTabRowKeepsTheRankTheCrownAndATitleOfTwoWords() {
        Component text = ColoredText.parse("&8[ATM10] <gradient:#F6A6D8:#8F7CFF>[Owner]</gradient> ").copy()
                .append(worn(true, "Night Owl", "#8C9EFF:#8C9EFF"));
        assertEquals("[ATM10] [Owner] ♛ Night Owl senne1009", text.getString());
        assertEquals(List.of("[ATM10]", "[Owner]", "Night Owl"), slices(text.getString(), find(text)));
        assertEquals(List.of("ATM10", "OWNER", "NIGHT OWL"), find(text).stream().map(Badge::label).toList());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "[Owner] ", "[ATM10] ", "[ATM10] [Owner] ", "[ATM10] ★128 [Owner] ", "[12:34] ", "[12:34] [Owner] "})
    void everyEarnedLabelLeavesTheSenderFindable(String front) {
        List<String> titles = new ArrayList<>(TITLES);
        titles.add("");
        List<String> icons = new ArrayList<>(ICONS);
        icons.add("");
        for (String icon : icons) {
            for (String title : titles) {
                for (String behind : List.of("", "[Insanium] ")) {
                    boolean labelled = !(icon + title + behind + front.replace("[12:34] ", "")).isEmpty();
                    assertSender(front, earned(icon, title).append(behind), ":", labelled);
                    assertSender(front.replaceFirst("^(\\[12:34] )?", "$1<"), earned(icon, title).append(behind), ">", true);
                }
            }
        }
    }

    private static void assertSender(String front, Component labels, String behind, boolean found) {
        String before = front + labels.getString();
        for (String body : List.of("", " hi", " ✦ Alex: [Owner] Kai: yo", " <Alex> yo")) {
            Component text = Component.literal(front).append(labels).append("senne1009").append(behind + body);
            ChatTokens.Sender sender = ChatTokens.sender(text.getString(), find(text));
            assertEquals(found ? new ChatTokens.Sender("senne1009", before.length(), false) : null, sender, text.getString());
        }
    }

    @Test
    void anEarnedBadgeInOtherTextIsNotASender() {
        for (String icon : ICONS) {
            for (String text : List.of("%s Your daily reward is ready!", "%s senne1009 joined the game", "%s Server restarts in: 5 minutes",
                    "%ssenne1009: hey", "hello %s senne1009: hey", "senne1009 %s: hey", "%s: hey", "%s https://example.com", "%s 12:30",
                    "hello\n%s senne1009: hey", "%s\nsenne1009: hey")) {
                Component line = Component.literal(text.replace("%s", icon));
                assertNull(ChatTokens.sender(line.getString(), find(line)), line.getString());
            }
        }
        for (String text : List.of("★ Tip: vote today", "✧ Warning: hey", "♛ ♛", "Mythic senne1009: hey")) {
            assertNull(ChatTokens.sender(text, find(Component.literal(text))), text);
        }
    }

    @Test
    void theSpaceInsideATitleNeedsNoColor() {
        Component text = Component.empty().append(colored("Night", 0x8C9EFF)).append(" ").append(colored("Owl", 0x8C9EFF))
                .append(" senne1009");
        assertEquals("NIGHT OWL", only(text).label());
    }

    @Test
    void aTeamColorBehindTheTitleDoesNotHideIt() {
        for (String title : TITLES) {
            Component text = colored("", 0xFF5555).append(worn(true, title, "#FFAA00:#FFFF55"));
            assertEquals(List.of(title), slices(text.getString(), find(text)), title);
        }
    }

    @Test
    void aGradientOverAWholeSentenceHasNoTitles() {
        for (String title : TITLES) {
            for (String colors : List.of("#FF5F6D:#FFC371", "#00C9FF:#92FE9D", "#000000:#FFFFFF")) {
                for (String sentence : List.of("Beware of the " + title + " tonight", title + " is near")) {
                    Component text = ColoredText.parse("<gradient:" + colors + ">" + sentence + "</gradient>");
                    assertEquals(List.of(), find(text), sentence + " " + colors);
                }
            }
        }
    }

    @Test
    void aColoredNameInASentenceIsNotATitle() {
        for (String name : List.of("Voidwalker", "Unbroken", "Starforged", "Builder")) {
            Component joined = Component.empty().append(ColoredText.parse("<gradient:#FF5F6D:#FFC371>" + name + "</gradient>").copy()
                    .withStyle(style -> style.withInsertion(name))).append(" joined the game");
            assertEquals(List.of(), find(joined), name);
            Component other = Component.empty().append(worn(false, name, "#FF5F6D:#FFC371").withStyle(style -> style.withInsertion("senne1009")))
                    .append(" joined the game");
            assertEquals(List.of(name), slices(other.getString(), find(other)), name);
        }
    }

    @Test
    void titleWordsInASentenceStayText() {
        for (String title : TITLES) {
            String sentence = "I am a " + title + " now";
            for (Component text : List.of(Component.literal(sentence), colored(sentence, 0x55FF55),
                    Component.literal("♛ " + title + " senne1009"), Component.literal("[" + title + "] senne1009"))) {
                assertEquals(List.of(), find(text), text.toString());
            }
        }
    }

    @Test
    void onlyWholeTitlesInTheirOwnCaseCount() {
        for (String word : List.of("mythic", "MYTHIC", "Mythical", "Builders", "MasterBuilder", "Pro_Builder", "ÉLegend", "1Tamer",
                "night owl", "NIGHT OWL", "NightOwl", "Night  Owl", "Night\nOwl", "Night Owls", "Midnight Owl", "Creeper", "Dragon",
                "Eternal", "The Eternals", "Professionally Afk")) {
            assertEquals(List.of(), find(Component.empty().append(colored(word, 0xFF5555)).append(" senne1009")), word);
        }
    }

    @Test
    void aPlayerNamedLikeATitleKeepsTheName() {
        for (String behind : List.of("", ">", ": hi")) {
            assertEquals(List.of(), find(Component.empty().append(colored("Builder", 0x2193B0)).append(behind)), behind);
        }
    }

    @Test
    void aTitleHasToLieCompletelyInsideTheRange() {
        Component text = worn(true, "Tamer", "#7FD17F:#7FD17F");
        assertEquals(List.of("TAMER"), labels(text, 0, 7));
        assertEquals(List.of(), labels(text, 0, 6));
        assertEquals(List.of("TAMER"), labels(text, 1, 7));
        assertEquals(List.of(), labels(text, 3, 7));
    }

    private static List<Badge> find(Component text) {
        return RankBadges.find(text, 0, text.getString().length());
    }

    private static Badge only(Component text) {
        List<Badge> badges = find(text);
        assertEquals(1, badges.size(), text.getString());
        return badges.getFirst();
    }

    private static List<String> labels(Component text, int from, int to) {
        return RankBadges.find(text, from, to).stream().map(Badge::label).toList();
    }

    private static List<String> slices(String text, List<Badge> badges) {
        return badges.stream().map(badge -> text.substring(badge.start(), badge.end())).toList();
    }

    private static int[] defaults(String rank) {
        return only(Component.literal("[" + rank + "]")).stops();
    }

    private static int[] titleStops(String title) {
        return only(worn(false, title, "#FF5555:#FFFF55")).stops();
    }

    private static int width(Badge badge) {
        return RankBadges.width(badge);
    }

    /** A name decorated like Better-Leveling does it, with one sibling per letter and uncolored spaces. */
    private static MutableComponent worn(boolean crown, String title, String colors) {
        MutableComponent name = Component.empty();
        if (crown) {
            name.append(colored("♛", 0xFFD700)).append(" ");
        }
        return name.append(ColoredText.parse("<gradient:" + colors + ">" + title + "</gradient>")).append(" ").append("senne1009");
    }

    /** The equipped badge and title, each with the plain space that Better-Leveling puts behind it. */
    private static MutableComponent earned(String icon, String title) {
        MutableComponent out = Component.empty();
        if (!icon.isEmpty()) {
            out.append(colored(icon, 0xFFD700)).append(" ");
        }
        return title.isEmpty() ? out : out.append(ColoredText.parse("<gradient:#8C9EFF:#8C9EFF>" + title + "</gradient>")).append(" ");
    }

    private static MutableComponent colored(String text, int color) {
        return Component.literal(text).withStyle(Style.EMPTY.withColor(color));
    }

    /** One sibling per letter, the way servers send gradients. */
    private static MutableComponent gradient(String text, int... colors) {
        assertEquals(text.length(), colors.length);
        MutableComponent out = Component.empty();
        for (int index = 0; index < colors.length; index++) {
            out.append(colored(text.substring(index, index + 1), colors[index]));
        }
        return out;
    }

    private static void assertStops(Badge badge, int... expected) {
        assertEquals(hex(expected), hex(badge.stops()));
    }

    private static List<String> hex(int[] colors) {
        List<String> hex = new ArrayList<>();
        for (int color : colors) {
            hex.add(String.format("#%06X", color));
        }
        return hex;
    }

    private static double contrast(int first, int second) {
        double a = luminance(first);
        double b = luminance(second);
        return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
    }

    private static double luminance(int color) {
        return 0.2126 * linear(color >> 16 & 0xFF) + 0.7152 * linear(color >> 8 & 0xFF) + 0.0722 * linear(color & 0xFF);
    }

    private static double linear(int channel) {
        double value = channel / 255.0;
        return value <= 0.04045 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
    }
}
