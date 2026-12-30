package com.senne.betterui;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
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
import net.minecraft.client.renderer.RenderType;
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
import org.joml.Matrix4f;

/** The tab list of every style but vanilla: one group per server, between the header and footer of the server. */
public final class TabList {
    private static final int TOP = 10;
    private static final int BOTTOM = 4;
    private static final int COLUMN_GAP = 2;
    private static final int COLUMN = 224;
    private static final int CUT_COLUMN = 112;
    private static final int MAX_ROWS = 20;
    private static final int BAR = 15;
    private static final int BAR_GAP = 2;
    private static final int LINE = 10;
    private static final int PING_WIDTH = 9;
    private static final int SPACE = 4;

    private static final int BACKGROUND = 0xF00E1320;
    private static final int RIM = 0xF005070C;
    private static final int PINK = 0xFFFF8FD2;
    private static final int PURPLE = 0xFFC58BFF;
    private static final int CYAN = 0xFF5CE1FF;
    private static final int DIVIDER = 0xFF232C42;
    private static final int HOURS = 0xFF9AA6BF;
    private static final int PING_GOOD = 0xFF4BE36A;
    private static final int PING_BAD = 0xFFFFC23D;
    private static final int PING_EMPTY = 0xFF2B3348;
    private static final int SPECTATOR = 0x90FFFFFF;
    private static final int ROW_ALPHA = 0xE6000000;
    private static final int UNTAGGED = 0xFF5A6788;

    /** A server that Better-TabList names in front of its players. */
    enum Server {
        ATM10("All the Mods 10", "ATM10", "atm10", 0xFFD9A520),
        MONS("All the Mons", "Mons", "mons", 0xFFD64545);

        private final String title;
        private final String shortTitle;
        private final ResourceLocation icon;
        private final int accent;

        Server(String title, String shortTitle, String icon, int accent) {
            this.title = title;
            this.shortTitle = shortTitle;
            this.icon = ResourceLocation.fromNamespaceAndPath(BetterUi.MOD_ID, "textures/icons/" + icon + ".png");
            this.accent = accent;
        }
    }

    private static final Pattern TAG = Pattern.compile(
            "\\[(?:(?<atm10>ATM10|All The Mods 10)|(?<mons>ATMons|Mons|All The Mons))]\\s*", Pattern.CASE_INSENSITIVE);

    /** A tab list line without the tag of its server. */
    record Tagged(@Nullable Server server, Component line) {
    }

    record Group<T>(@Nullable Server server, List<T> members) {
    }

    private record Entry(PlayerInfo info, @Nullable Server server, Component name, @Nullable Component hours, @Nullable Component score) {
    }

    /** The room around the panel, its columns and what is in a row. */
    record Spacing(int margin, int pad, int groupGap, int nameX, int edge) {
        static final Spacing OPEN = new Spacing(4, 6, 10, 16, 5);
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

    /** The header of the server: a first line in the wide letters when they have all of it, and the other lines. */
    private record Header(List<TabPlaytime.Cell> title, int titleScale, List<FormattedCharSequence> lines) {
        int height(boolean tight) {
            int gap = tight ? 3 : 7;
            int titled = titleScale == 0 ? 0 : (BadgeFont.HEIGHT + 1) * titleScale + (lines.isEmpty() ? 0 : tight ? 1 : 3);
            return gap + titled + lines.size() * LINE + gap + 1 + gap;
        }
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
            Tagged tagged = untag(names.apply(player));
            TabPlaytime playtime = TabPlaytime.of(tagged.line());
            Entry entry = new Entry(player, tagged.server(), playtime == null ? tagged.line() : playtime.name(),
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
        int top = tight ? 3 : 6;
        int bottom = tight ? 3 : 6;
        int width = 0;
        if (header != null) {
            Header parts = header(font, header, room, tight);
            top = parts.height(tight);
            width = parts.titleScale() == 0 ? 0 : Ui.smallWidth(plain(parts.title())) * parts.titleScale();
            for (FormattedCharSequence line : parts.lines()) {
                width = Math.max(width, font.width(line));
            }
        }
        if (footer != null) {
            List<FormattedCharSequence> lines = font.split(footer, room);
            bottom = footerHeight(lines.size(), tight);
            for (FormattedCharSequence line : lines) {
                width = Math.max(width, font.width(line));
            }
        }
        return new Chrome(top, bottom, width);
    }

    private static int footerHeight(int lines, boolean tight) {
        int gap = tight ? 3 : 7;
        return gap + 1 + gap + lines * LINE + (tight ? 1 : 4);
    }

    private static Header header(Font font, Component header, int room, boolean tight) {
        List<List<TabPlaytime.Cell>> lines = lines(header);
        if (lines.isEmpty()) {
            return new Header(List.of(), 0, List.of());
        }
        List<TabPlaytime.Cell> first = lines.getFirst();
        String title = plain(first);
        int scale = 0;
        if (title.codePoints().allMatch(BadgeFont::has)) {
            scale = Math.min(tight ? 2 : 3, room / Math.max(1, Ui.smallWidth(title)));
        }
        List<FormattedCharSequence> rest = new ArrayList<>();
        for (List<TabPlaytime.Cell> line : lines.subList(scale == 0 ? 0 : 1, lines.size())) {
            rest.addAll(line.isEmpty() ? List.of(FormattedCharSequence.EMPTY) : font.split(TabPlaytime.join(line), room));
        }
        return new Header(first, scale, rest);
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

    private static String plain(List<TabPlaytime.Cell> cells) {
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
        int hours = entry.hours() == null ? 0 : font.width(entry.hours()) + SPACE;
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
        int list = (titled ? BAR + BAR_GAP : 0) + rows * layout.mode().pitch - 1;
        int height = chrome.header() + list + chrome.footer();
        int x = (layout.width() - width) / 2;
        int y = TOP;
        frame(g, x, y, width, height);
        if (header != null) {
            drawHeader(g, font, header(font, header, room, tight), x, y, width, tight);
        }
        int left = x + spacing.pad() + (wanted - columns * columnWidth - between) / 2;
        for (int index = 0; index < groups.size(); index++) {
            int count = layout.columns().get(index);
            int groupWidth = count * columnWidth + (count - 1) * COLUMN_GAP;
            drawGroup(g, font, groups.get(index), titled, layout.mode(), left, y + chrome.header(), columnWidth, count);
            left += groupWidth + spacing.groupGap();
        }
        if (footer != null) {
            int gap = tight ? 3 : 7;
            int line = y + chrome.header() + list + gap;
            g.fill(x + 1, line, x + width - 1, line + 1, DIVIDER);
            int textY = line + 1 + gap;
            for (FormattedCharSequence text : font.split(footer, room)) {
                g.drawString(font, text, x + (width - font.width(text)) / 2, textY, 0xFFFFFFFF);
                textY += LINE;
            }
        }
    }

    private static void frame(GuiGraphics g, int x, int y, int width, int height) {
        g.fill(x, y, x + width, y + height, BACKGROUND);
        g.fill(x - 1, y - 1, x + width + 1, y, RIM);
        g.fill(x - 1, y + height, x + width + 1, y + height + 1, RIM);
        g.fill(x - 1, y, x, y + height, RIM);
        g.fill(x + width, y, x + width + 1, y + height, RIM);
        fillAcross(g, x, y, width, 1, PINK, CYAN);
        fillAcross(g, x, y + height - 1, width, 1, PINK, CYAN);
        g.fill(x, y + 1, x + 1, y + height - 1, PINK);
        g.fill(x + width - 1, y + 1, x + width, y + height - 1, CYAN);
    }

    private static void fillAcross(GuiGraphics g, int x, int y, int width, int height, int from, int to) {
        VertexConsumer buffer = g.bufferSource().getBuffer(RenderType.gui());
        Matrix4f pose = g.pose().last().pose();
        buffer.addVertex(pose, x, y, 0).setColor(from);
        buffer.addVertex(pose, x, y + height, 0).setColor(from);
        buffer.addVertex(pose, x + width, y + height, 0).setColor(to);
        buffer.addVertex(pose, x + width, y, 0).setColor(to);
        g.flush();
    }

    private static void drawHeader(GuiGraphics g, Font font, Header header, int x, int y, int width, boolean tight) {
        int gap = tight ? 3 : 7;
        int top = y + gap;
        if (header.titleScale() > 0) {
            int scale = header.titleScale();
            int titleWidth = Ui.smallWidth(plain(header.title()));
            g.pose().pushPose();
            g.pose().translate(x + (width - titleWidth * scale) / 2, top, 0);
            g.pose().scale(scale, scale, 1);
            if (header.title().stream().allMatch(cell -> cell.style().getColor() == null)) {
                Ui.small(g, plain(header.title()), 0, 0, PINK, PURPLE, CYAN);
            } else {
                drawColored(g, header.title());
            }
            g.pose().popPose();
            top += (BadgeFont.HEIGHT + 1) * scale + (header.lines().isEmpty() ? 0 : tight ? 1 : 3);
        }
        for (FormattedCharSequence line : header.lines()) {
            g.drawString(font, line, x + (width - font.width(line)) / 2, top, 0xFFFFFFFF);
            top += LINE;
        }
        int line = y + header.height(tight) - gap - 1;
        g.fill(x + 1, line, x + width - 1, line + 1, DIVIDER);
    }

    private static void drawColored(GuiGraphics g, List<TabPlaytime.Cell> title) {
        int x = 0;
        for (TabPlaytime.Cell cell : title) {
            String letter = Character.toString(cell.codePoint());
            int color = cell.style().getColor() == null ? 0xFFFFFF : cell.style().getColor().getValue();
            Ui.small(g, letter, x, 0, 0xFF000000 | color);
            x += Ui.smallWidth(letter) + BadgeFont.SPACING;
        }
    }

    private static void drawGroup(GuiGraphics g, Font font, Group<Entry> group, boolean titled, Mode mode, int x, int y,
            int columnWidth, int columns) {
        Server server = group.server();
        int accent = server == null ? UNTAGGED : server.accent;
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
            drawRow(g, font, group.members().get(index), accent, mode, rowX, rowY, columnWidth);
        }
    }

    private static void drawBar(GuiGraphics g, Font font, Server server, int count, int x, int y, int width, int edge) {
        g.fill(x, y, x + width, y + BAR, ROW_ALPHA | shade(server.accent, 0.55F));
        g.fill(x, y, x + width, y + 1, server.accent);
        RenderSystem.enableBlend();
        g.blit(server.icon, x + 4, y + 3, 10, 10, 0, 0, 16, 16, 16, 16);
        String number = Integer.toString(count);
        int room = width - 18 - font.width(number) - 2 * edge;
        String title = Ui.smallWidth(server.title) <= room ? server.title : server.shortTitle;
        if (Ui.smallWidth(title) <= room) {
            Ui.small(g, title, x + 18, y + 5, 0xFFFFFFFF);
        }
        g.drawString(font, number, x + width - edge - font.width(number), y + 4, 0xFFFFFFFF);
    }

    private static int shade(int accent, float towardsPanel) {
        return FastColor.ARGB32.lerp(towardsPanel, accent, BACKGROUND) & 0xFFFFFF;
    }

    private static void drawRow(GuiGraphics g, Font font, Entry entry, int accent, Mode mode, int x, int y, int width) {
        int height = mode.pitch - 1;
        fillAcross(g, x, y, width, height, ROW_ALPHA | shade(accent, 0.72F), ROW_ALPHA | shade(accent, 0.9F));
        g.fill(x, y, x + 1, y + height, accent);
        int textY = y + (height - 7) / 2;
        int nameX = mode.spacing.nameX();
        head(g, entry.info(), x + nameX - 12, y + (height - 8) / 2);
        GameProfile profile = entry.info().getProfile();
        int color = entry.info().getGameMode() == GameType.SPECTATOR ? SPECTATOR : 0xFFFFFFFF;
        int room = width - nameX - SPACE - trailing(font, entry) - mode.spacing.edge();
        Component name = NameBadges.fit(font, entry.name(), profile.getName(), room);
        if (!NameBadges.draw(g, font, name, x + nameX, textY, color)) {
            g.drawString(font, name, x + nameX, textY, color);
        }
        int pingX = x + width - mode.spacing.edge() - PING_WIDTH;
        int right = pingX - SPACE;
        if (entry.hours() != null) {
            right -= font.width(entry.hours());
            g.drawString(font, entry.hours().getString(), right, textY, HOURS);
            right -= SPACE;
        }
        if (entry.score() != null) {
            g.drawString(font, entry.score(), right - font.width(entry.score()), textY, 0xFFFFFFFF);
        }
        ping(g, entry.info().getLatency(), pingX, textY + 7);
    }

    private static void head(GuiGraphics g, PlayerInfo info, int x, int y) {
        Minecraft minecraft = Minecraft.getInstance();
        Player player = minecraft.level == null ? null : minecraft.level.getPlayerByUUID(info.getProfile().getId());
        boolean upsideDown = player != null && LivingEntityRenderer.isEntityUpsideDown(player);
        boolean hat = player != null && player.isModelPartShown(PlayerModelPart.HAT);
        RenderSystem.enableBlend();
        PlayerFaceRenderer.draw(g, info.getSkin().texture(), x, y, 8, hat, upsideDown);
    }

    /** The bars of vanilla's thresholds, so that five means the same as its icon. */
    static int bars(int latency) {
        if (latency < 0) {
            return 0;
        }
        return latency < 150 ? 5 : latency < 300 ? 4 : latency < 600 ? 3 : latency < 1000 ? 2 : 1;
    }

    private static void ping(GuiGraphics g, int latency, int x, int bottom) {
        int filled = bars(latency);
        for (int bar = 0; bar < 5; bar++) {
            int color = bar >= filled ? PING_EMPTY : filled > 2 ? PING_GOOD : PING_BAD;
            g.fill(x + bar * 2, bottom - 2 - bar, x + bar * 2 + 1, bottom, color);
        }
    }
}
