package com.senne.betterui;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.numbers.StyledFormat;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.level.GameType;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.ReadOnlyScoreInfo;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;
import org.jetbrains.annotations.Nullable;

/** The tab list of every style but vanilla: one group per server, between the header and footer of the server. */
public final class TabList {
    private static final int TOP = 12;
    private static final int BOTTOM = 4;
    private static final int COLUMN_GAP = 2;
    private static final int COLUMN = 240;
    private static final int CUT_COLUMN = 112;
    private static final int MAX_ROWS = 20;
    private static final int BAR = 15;
    private static final int BAR_GAP = 1;
    private static final int LINE = 10;
    private static final int PING_WIDTH = 7;
    private static final int PING_GAP = 5;
    private static final int SPACE = 4;

    private static final int BACKGROUND = 0xC8181418;
    private static final int ROW_ALPHA = 0xBE000000;
    private static final int ROW_DARK = 0x96140C0A;
    private static final int ROW_LIGHT = 0x5F140C0A;
    private static final int BAR_LIGHT = 0xFFFFFFFF;
    private static final int BAR_DARK = 0xFF2A0F10;
    private static final int BAR_SHADOW = 0xFF1A0C04;
    private static final int HOURS = 0xFFC4A78E;
    private static final int FOOTER = 0xFFE8D3BD;
    private static final int PING_GOOD = 0xFF6FE86A;
    private static final int PING_BAD = 0xFFFFC93C;
    private static final int PING_EMPTY = 0xFF5B463C;
    private static final int SPECTATOR = 0x90FFFFFF;

    /** A server that Better-TabList names in front of its players. */
    enum Server {
        ATM10("All The Mods 10", "ATM10", "atm10", 0xFFDBA11C, 0xFFE6CF8E),
        MONS("All The Mons", "Mons", "mons", 0xFFC8373C, 0xFFEAB0AE);

        private final String title;
        private final String shortTitle;
        private final ResourceLocation icon;
        final int accent;
        final int hours;
        final int rowLight;
        final int rowDark;

        Server(String title, String shortTitle, String icon, int accent, int hours) {
            this.title = title;
            this.shortTitle = shortTitle;
            this.icon = ResourceLocation.fromNamespaceAndPath(BetterUi.MOD_ID, "textures/icons/" + icon + ".png");
            this.accent = accent;
            this.hours = hours;
            this.rowLight = shade(accent, 92);
            this.rowDark = shade(accent, 68);
        }
    }

    private static final Pattern TAG = Pattern.compile(
            "\\[(?:(?<atm10>ATM10|All The Mods 10)|(?<mons>ATMons|Mons|All The Mons))]\\s*", Pattern.CASE_INSENSITIVE);

    /** A row colour: the accent of a server, darkened until its strongest channel is {@code peak}. */
    private static int shade(int accent, int peak) {
        int red = FastColor.ARGB32.red(accent);
        int green = FastColor.ARGB32.green(accent);
        int blue = FastColor.ARGB32.blue(accent);
        // Taking a little of the grey out keeps the hue when it gets this dark.
        float grey = 0.15F * Math.min(red, Math.min(green, blue));
        float scale = peak / (Math.max(red, Math.max(green, blue)) - grey);
        return ROW_ALPHA | Math.round((red - grey) * scale) << 16 | Math.round((green - grey) * scale) << 8
                | Math.round((blue - grey) * scale);
    }

    /** A tab list line without the tag of its server. */
    record Tagged(@Nullable Server server, Component line) {
    }

    record Group<T>(@Nullable Server server, List<T> members) {
    }

    private record Entry(PlayerInfo info, @Nullable Server server, Component name, @Nullable NamePlates.Plate plate,
            @Nullable Component hours, @Nullable Component score) {
    }

    /** The room around the panel, its columns and what is in a row. */
    record Spacing(int margin, int pad, int groupGap, int nameX, int edge) {
        static final Spacing OPEN = new Spacing(4, 10, 8, 15, 5);
        static final Spacing CLOSE = new Spacing(2, 3, 4, 14, 2);
    }

    /** How the rows are packed, from the one that looks best to the one that holds the most. */
    enum Mode {
        ROOMY(14, COLUMN, Spacing.OPEN), COMPACT(10, COLUMN, Spacing.OPEN), NARROW(10, COLUMN, Spacing.CLOSE),
        CUT(10, CUT_COLUMN, Spacing.CLOSE);

        final int pitch;
        private final int narrowest;
        final Spacing spacing;

        Mode(int pitch, int narrowest, Spacing spacing) {
            this.pitch = pitch;
            this.narrowest = narrowest;
            this.spacing = spacing;
        }

        boolean tight() {
            return this != ROOMY;
        }
    }

    /** The height of what is above and below the list, and the width that it would like. */
    record Chrome(int header, int footer, int width) {
    }

    @FunctionalInterface
    interface Measure {
        Chrome measure(int room, boolean tight, boolean pixel);
    }

    /** The scale of the panel on top of the GUI scale, and how the list is packed in the window of that scale. */
    record Layout(float scale, Mode mode, int width, List<Integer> columns, int columnWidth) {
    }

    private record Pass(List<Float> scales, List<Mode> modes) {
    }

    private TabList() {
    }

    public static void render(GuiGraphics g, List<PlayerInfo> players, Scoreboard scoreboard, @Nullable Objective objective,
            @Nullable Component header, @Nullable Component footer, Function<PlayerInfo, Component> names) {
        Minecraft minecraft = Minecraft.getInstance();
        Font smooth = UiFonts.select(minecraft.font);
        Font pixel = UiFonts.pixel(minecraft.font);
        int guiScale = (int) minecraft.getWindow().getGuiScale();
        List<Entry> entries = new ArrayList<>(players.size());
        Server own = null;
        for (PlayerInfo player : players) {
            Component line = names.apply(player);
            Tagged tagged = untag(line);
            TabPlaytime playtime = TabPlaytime.of(tagged.line());
            // Rebuilding the line can lose the plate, so it is read first.
            Entry entry = new Entry(player, tagged.server(), playtime == null ? tagged.line() : playtime.name(),
                    NamePlates.find(line).orElse(null),
                    playtime == null ? null : playtime.hours(), score(player, scoreboard, objective));
            entries.add(entry);
            if (minecraft.player != null && player.getProfile().getId().equals(minecraft.player.getUUID())) {
                own = tagged.server();
            }
        }
        List<Group<Entry>> groups = group(entries, Entry::server, own);
        boolean titled = groups.stream().anyMatch(group -> group.server() != null);
        Layout layout = plan(g.guiWidth(), g.guiHeight(), guiScale, groups.stream().map(group -> group.members().size()).toList(),
                titled, widest(smooth, entries), widest(pixel, entries),
                (room, tight, small) -> chrome(small ? pixel : smooth, header, footer, room, tight));
        Font font = onePixel(layout.scale(), guiScale) ? pixel : smooth;
        g.pose().pushPose();
        g.pose().scale(layout.scale(), layout.scale(), 1);
        draw(g, font, layout, groups, titled, header, footer);
        g.pose().popPose();
    }

    private static int widest(Font font, List<Entry> entries) {
        return entries.stream()
                .mapToInt(entry -> NameBadges.width(font, entry.name()) + SPACE + trailing(font, entry))
                .max().orElse(0);
    }

    /** Whether a GUI pixel of the panel is one screen pixel or less, where the smooth font cannot be read. */
    static boolean onePixel(float scale, int guiScale) {
        return scale <= 1F / Math.max(1, guiScale);
    }

    static Tagged untag(Component line) {
        List<TabPlaytime.Cell> cells = TabPlaytime.cells(line);
        StringBuilder text = new StringBuilder();
        // One char for every cell, so that the offsets of the matcher are indexes of the cells.
        cells.forEach(cell -> text.append(Character.isBmpCodePoint(cell.codePoint()) ? (char) cell.codePoint() : '\uFFFD'));
        Matcher matcher = TAG.matcher(text);
        if (!matcher.find()) {
            return new Tagged(null, line);
        }
        List<TabPlaytime.Cell> rest = new ArrayList<>(cells);
        rest.subList(matcher.start(), matcher.end()).clear();
        return new Tagged(matcher.group("atm10") != null ? Server.ATM10 : Server.MONS, TabPlaytime.join(rest));
    }

    /** The own server first; players without a tag belong to it, or make a group without title when its tag is unknown. */
    static <T> List<Group<T>> group(List<T> members, Function<T, Server> server, @Nullable Server own) {
        Map<Server, List<T>> groups = new LinkedHashMap<>();
        groups.put(own, new ArrayList<>());
        for (Server other : Server.values()) {
            groups.putIfAbsent(other, new ArrayList<>());
        }
        for (T member : members) {
            Server tagged = server.apply(member);
            groups.get(tagged == null ? own : tagged).add(member);
        }
        return groups.entrySet().stream().filter(group -> !group.getValue().isEmpty())
                .map(group -> new Group<>(group.getKey(), group.getValue())).toList();
    }

    /** Every name whole on whole screen pixels, then cut names, and only then a panel below one screen pixel. */
    static Layout plan(int screenWidth, int screenHeight, int guiScale, List<Integer> sizes, boolean titled, int widest,
            int pixelWidest, Measure measure) {
        int steps = Math.max(1, guiScale);
        List<Float> whole = IntStream.range(0, steps).mapToObj(step -> (float) (steps - step) / steps).toList();
        List<Pass> passes = List.of(new Pass(whole, List.of(Mode.ROOMY, Mode.COMPACT, Mode.NARROW)), new Pass(whole, List.of(Mode.CUT)),
                new Pass(List.of(0.75F / steps, 0.5F / steps), List.of(Mode.values())));
        Layout last = null;
        for (Pass pass : passes) {
            for (float scale : pass.scales()) {
                int width = (int) (screenWidth / scale);
                int height = (int) (screenHeight / scale);
                boolean pixel = onePixel(scale, guiScale);
                for (Mode mode : pass.modes()) {
                    Spacing spacing = mode.spacing;
                    int room = width - 2 * (spacing.margin() + spacing.pad());
                    Chrome chrome = measure.measure(room, mode.tight(), pixel);
                    int list = height - TOP - BOTTOM - chrome.header() - chrome.footer() - (titled ? BAR + BAR_GAP : 0);
                    int rows = Math.max(1, Math.min(MAX_ROWS, list / mode.pitch));
                    List<Integer> columns = sizes.stream().map(size -> Math.max(1, Math.ceilDiv(size, rows))).toList();
                    int columnWidth = Math.min(COLUMN, (room - between(columns, spacing)) / Math.max(1, total(columns)));
                    last = new Layout(scale, mode, width, columns, Math.max(spacing.nameX(), columnWidth));
                    int needed = spacing.nameX() + (pixel ? pixelWidest : widest) + spacing.edge();
                    if (list >= mode.pitch && columnWidth >= Math.min(needed, mode.narrowest)) {
                        return last;
                    }
                }
            }
        }
        return last;
    }

    private static int total(List<Integer> columns) {
        return columns.stream().mapToInt(Integer::intValue).sum();
    }

    private static int between(List<Integer> columns, Spacing spacing) {
        return Math.max(0, columns.size() - 1) * spacing.groupGap() + Math.max(0, total(columns) - columns.size()) * COLUMN_GAP;
    }

    private static Chrome chrome(Font font, @Nullable Component header, @Nullable Component footer, int room, boolean tight) {
        TabHeader top = TabHeader.of(font, header, room, tight);
        List<FormattedCharSequence> lines = footerLines(font, footer, room);
        int width = top.width(font);
        for (FormattedCharSequence line : lines) {
            width = Math.max(width, font.width(line));
        }
        return new Chrome(top.height(tight), footerHeight(lines.size(), tight), width);
    }

    private static List<FormattedCharSequence> footerLines(Font font, @Nullable Component footer, int room) {
        List<FormattedCharSequence> split = new ArrayList<>();
        for (List<TabPlaytime.Cell> line : footer == null ? List.<List<TabPlaytime.Cell>>of() : lines(footer)) {
            split.addAll(line.isEmpty() ? List.of(FormattedCharSequence.EMPTY) : font.split(TabPlaytime.join(line), room));
        }
        return split;
    }

    private static int footerHeight(int lines, boolean tight) {
        if (lines == 0) {
            return tight ? 3 : 10;
        }
        return lines * LINE + (tight ? 7 : 18);
    }

    /** The lines of a text, without the empty ones that only keep space above and below it. */
    static List<List<TabPlaytime.Cell>> lines(Component text) {
        List<List<TabPlaytime.Cell>> lines = new ArrayList<>();
        List<TabPlaytime.Cell> line = new ArrayList<>();
        for (TabPlaytime.Cell cell : TabPlaytime.cells(text)) {
            if (cell.codePoint() == '\n') {
                lines.add(line);
                line = new ArrayList<>();
            } else {
                line.add(cell);
            }
        }
        lines.add(line);
        while (!lines.isEmpty() && blank(lines.getFirst())) {
            lines.removeFirst();
        }
        while (!lines.isEmpty() && blank(lines.getLast())) {
            lines.removeLast();
        }
        return lines;
    }

    private static boolean blank(List<TabPlaytime.Cell> line) {
        return line.stream().allMatch(cell -> Character.isWhitespace(cell.codePoint()));
    }

    static String plain(List<TabPlaytime.Cell> cells) {
        StringBuilder text = new StringBuilder();
        cells.forEach(cell -> text.appendCodePoint(cell.codePoint()));
        return text.toString();
    }

    private static @Nullable Component score(PlayerInfo player, Scoreboard scoreboard, @Nullable Objective objective) {
        if (objective == null || player.getGameMode() == GameType.SPECTATOR) {
            return null;
        }
        ReadOnlyScoreInfo info = scoreboard.getPlayerScoreInfo(ScoreHolder.fromGameProfile(player.getProfile()), objective);
        if (objective.getRenderType() == ObjectiveCriteria.RenderType.HEARTS) {
            int halves = info == null ? 0 : info.value();
            return Component.literal(halves / 2 + (halves % 2 == 0 ? "" : ".5") + "\u2764").withColor(0xFF5555);
        }
        return ReadOnlyScoreInfo.safeFormatValue(info, objective.numberFormatOrDefault(StyledFormat.PLAYER_LIST_DEFAULT));
    }

    /** The width of what is behind the name in a row, without the room at the edge. */
    private static int trailing(Font font, Entry entry) {
        int hours = entry.hours() == null ? 0 : font.width(entry.hours()) + PING_GAP;
        int score = entry.score() == null ? 0 : font.width(entry.score()) + SPACE;
        return score + hours + PING_WIDTH;
    }

    private static void draw(GuiGraphics g, Font font, Layout layout, List<Group<Entry>> groups, boolean titled,
            @Nullable Component header, @Nullable Component footer) {
        boolean tight = layout.mode().tight();
        Spacing spacing = layout.mode().spacing;
        int room = layout.width() - 2 * (spacing.margin() + spacing.pad());
        Chrome chrome = chrome(font, header, footer, room, tight);
        int between = between(layout.columns(), spacing);
        int columns = total(layout.columns());
        int wanted = Math.max(columns * layout.columnWidth() + between, Math.min(chrome.width(), room));
        int columnWidth = (wanted - between) / Math.max(1, columns);
        int width = wanted + 2 * spacing.pad();
        int rows = 0;
        for (int index = 0; index < groups.size(); index++) {
            rows = Math.max(rows, Math.ceilDiv(groups.get(index).members().size(), layout.columns().get(index)));
        }
        int list = (titled ? BAR + BAR_GAP : 0) + rows * layout.mode().pitch;
        int height = chrome.header() + list + chrome.footer();
        int x = (layout.width() - width) / 2;
        int y = TOP;
        g.fill(x, y, x + width, y + height, BACKGROUND);
        TabHeader.of(font, header, room, tight).draw(g, font, x, y, width, room, tight);
        int left = x + spacing.pad() + (wanted - columns * columnWidth - between) / 2;
        for (int index = 0; index < groups.size(); index++) {
            int count = layout.columns().get(index);
            int groupWidth = count * columnWidth + (count - 1) * COLUMN_GAP;
            drawGroup(g, font, groups.get(index), titled, layout.mode(), left, y + chrome.header(), columnWidth, count);
            left += groupWidth + spacing.groupGap();
        }
        int textY = y + chrome.header() + list + (tight ? 4 : 9);
        for (FormattedCharSequence text : footerLines(font, footer, room)) {
            g.drawString(font, text, x + (width - font.width(text)) / 2, textY, FOOTER);
            textY += LINE;
        }
    }

    private static void drawGroup(GuiGraphics g, Font font, Group<Entry> group, boolean titled, Mode mode, int x, int y,
            int columnWidth, int columns) {
        Server server = group.server();
        int width = columns * columnWidth + (columns - 1) * COLUMN_GAP;
        if (titled) {
            if (server != null) {
                drawBar(g, font, server, group.members().size(), x, y, width, mode.spacing.edge());
            }
            y += BAR + BAR_GAP;
        }
        int perColumn = Math.ceilDiv(group.members().size(), columns);
        for (int index = 0; index < group.members().size(); index++) {
            int rowX = x + index / perColumn * (columnWidth + COLUMN_GAP);
            int rowY = y + index % perColumn * mode.pitch;
            boolean first = index % perColumn % 2 == 0;
            int background = server == null ? first ? ROW_DARK : ROW_LIGHT : first ? server.rowLight : server.rowDark;
            drawRow(g, font, group.members().get(index), background, server == null ? HOURS : server.hours, mode, rowX, rowY,
                    columnWidth);
        }
    }

    private static void drawBar(GuiGraphics g, Font font, Server server, int count, int x, int y, int width, int edge) {
        g.fill(x, y, x + width, y + BAR, server.accent);
        g.fill(x, y, x + width, y + 1, FastColor.ARGB32.lerp(0.42F, server.accent, BAR_LIGHT));
        g.fill(x, y + BAR - 1, x + width, y + BAR, FastColor.ARGB32.lerp(0.42F, server.accent, BAR_DARK));
        RenderSystem.enableBlend();
        g.blit(server.icon, x + 3, y + 2, 11, 11, 0, 0, 16, 16, 16, 16);
        int shadow = FastColor.ARGB32.lerp(0.6F, server.accent, BAR_SHADOW);
        String number = Integer.toString(count);
        int room = width - 18 - font.width(number) - 2 * edge;
        String title = font.width(server.title) <= room ? server.title : server.shortTitle;
        if (font.width(title) <= room) {
            raised(g, font, title, x + 18, y + 4, shadow);
        }
        raised(g, font, number, x + width - edge - font.width(number), y + 4, shadow);
    }

    private static void raised(GuiGraphics g, Font font, String text, int x, int y, int shadow) {
        g.drawString(font, text, x + 1, y + 1, shadow, false);
        g.drawString(font, text, x, y, 0xFFFFFFFF, false);
    }

    /** The plate of a row, which a name that does not fit with it goes without. */
    static @Nullable NamePlates.Plate fitting(Font font, Component name, @Nullable NamePlates.Plate plate, int room) {
        return plate != null && NameBadges.width(font, name, plate) <= room ? plate : null;
    }

    private static void drawRow(GuiGraphics g, Font font, Entry entry, int background, int hours, Mode mode, int x, int y,
            int width) {
        int height = mode.pitch;
        g.fill(x, y, x + width, y + height, background);
        int textY = y + (height - 7) / 2;
        int nameX = mode.spacing.nameX();
        head(g, entry.info(), x + nameX - 12, y + (height - 8) / 2);
        GameProfile profile = entry.info().getProfile();
        int color = entry.info().getGameMode() == GameType.SPECTATOR ? SPECTATOR : 0xFFFFFFFF;
        int room = width - nameX - SPACE - trailing(font, entry) - mode.spacing.edge();
        NamePlates.Plate plate = fitting(font, entry.name(), entry.plate(), room);
        Component name = plate == null ? NameBadges.fit(font, entry.name(), profile.getName(), room) : entry.name();
        if (!NameBadges.draw(g, font, name, x + nameX, textY, color, plate)) {
            g.drawString(font, name, x + nameX, textY, color);
        }
        int pingX = x + width - mode.spacing.edge() - PING_WIDTH;
        int right = pingX;
        if (entry.hours() != null) {
            right -= PING_GAP + font.width(entry.hours());
            g.drawString(font, entry.hours().getString(), right, textY, hours);
        }
        if (entry.score() != null) {
            g.drawString(font, entry.score(), right - SPACE - font.width(entry.score()), textY, 0xFFFFFFFF);
        }
        ping(g, entry.info().getLatency(), pingX, textY + 8);
    }

    private static void head(GuiGraphics g, PlayerInfo info, int x, int y) {
        Minecraft minecraft = Minecraft.getInstance();
        Player player = minecraft.level == null ? null : minecraft.level.getPlayerByUUID(info.getProfile().getId());
        boolean upsideDown = player != null && LivingEntityRenderer.isEntityUpsideDown(player);
        boolean hat = player != null && player.isModelPartShown(PlayerModelPart.HAT);
        RenderSystem.enableBlend();
        PlayerFaceRenderer.draw(g, info.getSkin().texture(), x, y, 8, hat, upsideDown);
    }

    /** The bars of vanilla's thresholds; the list draws four, so the best two look the same. */
    static int bars(int latency) {
        if (latency < 0) {
            return 0;
        }
        return latency < 150 ? 5 : latency < 300 ? 4 : latency < 600 ? 3 : latency < 1000 ? 2 : 1;
    }

    private static void ping(GuiGraphics g, int latency, int x, int bottom) {
        int filled = bars(latency);
        for (int bar = 0; bar < 4; bar++) {
            int color = bar >= filled ? PING_EMPTY : filled > 3 ? PING_GOOD : PING_BAD;
            g.fill(x + bar * 2, bottom - 1 - 2 * bar, x + bar * 2 + 1, bottom, color);
        }
    }
}
