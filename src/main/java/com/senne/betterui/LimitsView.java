package com.senne.betterui;

import com.google.gson.JsonObject;
import com.senne.betterui.HubLayout.Rect;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalDouble;
import java.util.function.IntConsumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.jetbrains.annotations.Nullable;

/** Composes Limits: the groups nearest to their cap, next to the usage and placed blocks of the selected one. */
final class LimitsView {
    static final int GAP = 10;
    static final int ROW_GAP = 4;
    static final int ROWS = 6;
    static final int MIN_ROW = 32;
    static final int MIN_DETAIL = 204;
    static final int SIDE_BY_SIDE = 340;
    static final int BLOCK_ROW = 24;
    private static final int PAD = 8;
    private static final int BUTTON = 20;
    private static final int SMALL_ICON = 24;
    private static final int LARGE_ICON = 32;
    private static final int LARGE_ICON_ROW = 40;
    private static final int ROOMY_DETAIL = 300;
    private static final int METER = 20;
    private static final int METER_COLUMNS = 240;
    private static final int HEADING = 20;
    private static final double WARNING = 0.75;
    // Better-Limits refuses to highlight blocks beyond this distance.
    private static final int HIGHLIGHT_RANGE = 256;

    record Layout(Rect list, Rect detail, int rowHeight) {
        /** Fills the visible height; a smaller screen scrolls, and the narrowest one stacks both panes. */
        static Layout of(int width, int viewportHeight, int groups) {
            int pager = groups > ROWS ? ROW_GAP + BUTTON : 0;
            int rows = Math.min(groups, ROWS);
            int needed = rows * (MIN_ROW + ROW_GAP) - ROW_GAP + pager;
            if (width < SIDE_BY_SIDE) {
                Rect list = new Rect(0, 0, width, needed);
                int top = list.bottom() + GAP;
                return new Layout(list, new Rect(0, top, width, Math.max(MIN_DETAIL, viewportHeight - top)), MIN_ROW);
            }
            int height = Math.max(viewportHeight, Math.max(needed, MIN_DETAIL));
            int listWidth = width * 5 / 11;
            int rowHeight = Math.max(MIN_ROW, (height - pager + ROW_GAP) / ROWS - ROW_GAP);
            return new Layout(new Rect(0, 0, listWidth, height), new Rect(listWidth + GAP, 0, width - listWidth - GAP, height), rowHeight);
        }

        int height() {
            return Math.max(list.bottom(), detail.bottom());
        }
    }

    /** A negative limit is no limit; a limit of 0 forbids the block. */
    record Usage(String label, double used, double limit) {
        @Nullable
        static Usage of(String label, JsonObject group, String countKey, String limitKey) {
            OptionalDouble count = HubData.number(group, countKey);
            return count.isEmpty() ? null : new Usage(label, count.getAsDouble(), HubData.number(group, limitKey).orElse(-1));
        }

        boolean capped() {
            return limit >= 0;
        }

        double fraction() {
            if (!capped()) {
                return -1;
            }
            return used >= limit ? Math.max(1, used / Math.max(1, limit)) : used / limit;
        }

        int color(int neutral) {
            return fraction() >= 1 ? UiPalette.RED : neutral;
        }

        String brief() {
            return label + " " + HubData.amount(used) + (capped() ? "/" + HubData.amount(limit) : "");
        }

        String text() {
            if (!capped()) {
                return HubData.amount(used) + ", no limit";
            }
            return limit == 0 && used == 0 ? "Not allowed" : HubData.amount(used) + " / " + HubData.amount(limit);
        }
    }

    record Block(String dimension, int x, int y, int z, OptionalDouble distance, String owner) {
        @Nullable
        static Block of(JsonObject placed) {
            OptionalDouble x = HubData.number(placed, "x");
            OptionalDouble y = HubData.number(placed, "y");
            OptionalDouble z = HubData.number(placed, "z");
            return x.isEmpty() || y.isEmpty() || z.isEmpty() ? null
                    : new Block(HubData.string(placed, "dimension"), (int) x.getAsDouble(), (int) y.getAsDouble(), (int) z.getAsDouble(),
                            HubData.number(placed, "distance"), HubData.string(placed, "owner"));
        }

        String position() {
            return x + ", " + y + ", " + z;
        }

        String where() {
            String place = dimensionName(dimension);
            if (distance.isPresent()) {
                long blocks = Math.round(distance.getAsDouble());
                place = (blocks == 1 ? "1 block" : HubData.amount(blocks) + " blocks") + (isTooFar() ? " (max " + HIGHLIGHT_RANGE + ")" : "");
            }
            return owner.isEmpty() ? place : place + " · " + owner;
        }

        // Better-Limits only highlights blocks in the player's own dimension, which are the ones with a distance.
        boolean canHighlight() {
            return distance.isPresent() && !isTooFar() && !dimension.isEmpty();
        }

        boolean isTooFar() {
            return distance.orElse(0) > HIGHLIGHT_RANGE;
        }

        String argument() {
            return dimension + " " + x + " " + y + " " + z;
        }
    }

    /** Without block positions from the server, {@code placed} is null. */
    record Group(String key, String name, String icon, @Nullable Usage own, @Nullable Usage team, @Nullable List<Block> placed) {
        List<Usage> usages() {
            return Stream.of(own, team).filter(Objects::nonNull).toList();
        }

        @Nullable
        Usage nearest() {
            return usages().stream().max(Comparator.comparingDouble(Usage::fraction)).orElse(null);
        }

        double fraction() {
            return usages().stream().mapToDouble(Usage::fraction).max().orElse(-1);
        }

        boolean inUse() {
            return usages().stream().anyMatch(usage -> usage.used() > 0);
        }

        String status() {
            if (usages().isEmpty()) {
                return "Usage is not available";
            }
            if (usages().stream().noneMatch(Usage::capped)) {
                return "No limit";
            }
            if (isForbidden()) {
                return "Cannot be placed on this server";
            }
            if (fraction() >= 1) {
                return own != null && own.fraction() >= 1 ? "Your limit is reached" : "Your team's limit is reached";
            }
            return HubData.amount(left()) + " more can be placed";
        }

        /** Names in the list what needs attention, and is empty while there is plenty of room. */
        String tag() {
            if (isForbidden()) {
                return "Not allowed";
            }
            if (fraction() >= 1) {
                return "Full";
            }
            return fraction() >= WARNING ? HubData.amount(left()) + " left" : "";
        }

        /** Forbidden for everyone with nothing placed, so usage would only repeat the status. */
        boolean isUnusedBan() {
            return !usages().isEmpty() && usages().stream().allMatch(usage -> usage.limit() == 0) && !inUse() && (placed == null || placed.isEmpty());
        }

        private boolean isForbidden() {
            return usages().stream().anyMatch(usage -> usage.limit() == 0);
        }

        private double left() {
            return usages().stream().filter(Usage::capped).mapToDouble(usage -> usage.limit() - usage.used()).min().orElseThrow();
        }

        String blocksTitle() {
            return isPartial() ? "Nearest blocks" : "Placed blocks";
        }

        String blocksCount() {
            if (placed == null) {
                return "";
            }
            return isPartial() ? HubData.amount(placed.size()) + " of " + HubData.amount(team.used()) : HubData.amount(placed.size());
        }

        String blocksNotice() {
            return missesBlocks() ? "Positions are not available" : "No blocks placed";
        }

        /** The Limits menu lists every block, also those the snapshot leaves out. */
        boolean missesBlocks() {
            return placed == null || isPartial();
        }

        private boolean isPartial() {
            return placed != null && team != null && placed.size() < team.used();
        }
    }

    private JsonObject source;
    private List<Group> groups = List.of();
    private String selectedKey = "";
    private int groupPage;
    private int blockPage;

    /** Draws in content coordinates and returns the content height. */
    int draw(BetterUiScreen s, JsonObject root, int width, int height) {
        JsonObject limits = HubData.section(root, "limits");
        if (source != root) {
            source = root;
            groups = groups(limits);
        }
        if (groups.isEmpty()) {
            return notice(s, limits == null ? "Not available on this server" : "No blocks are limited on this server", width, height);
        }
        Group selected = selected();
        Layout layout = Layout.of(width, height, groups.size());
        list(s, layout, selected);
        detail(s, selected, layout.detail());
        return layout.height();
    }

    void leave() {
    }

    /** Nearest to a cap first, then in the server's order; unlimited groups come last. */
    static List<Group> groups(@Nullable JsonObject limits) {
        List<Group> result = new ArrayList<>();
        Map<String, Integer> copies = new HashMap<>();
        for (JsonObject group : HubData.objects(limits, "groups")) {
            String name = HubData.string(group, "name");
            List<Block> placed = group.has("placed") && group.get("placed").isJsonArray()
                    ? HubData.objects(group, "placed").stream().map(Block::of).filter(Objects::nonNull).toList() : null;
            // Names are not unique in Better-Limits, and the snapshot has no other id.
            String key = name + "#" + copies.merge(name, 1, Integer::sum);
            result.add(new Group(key, name.isEmpty() ? "Unnamed limit" : name, HubData.string(group, "icon"),
                    Usage.of("You", group, "count", "limit"), Usage.of("Team", group, "teamCount", "teamLimit"), placed));
        }
        result.sort(Comparator.comparingDouble(Group::fraction).reversed().thenComparing(group -> !group.inUse()));
        return result;
    }

    static int pages(int count, int perPage) {
        return Math.max(1, Math.ceilDiv(count, perPage));
    }

    static <T> List<T> page(List<T> entries, int page, int perPage) {
        return entries.subList(page * perPage, Math.min(entries.size(), (page + 1) * perPage));
    }

    static int blocksPerPage(int room, int count) {
        int all = Math.max(1, room / BLOCK_ROW);
        return count <= all ? all : Math.max(1, (room - BUTTON - ROW_GAP) / BLOCK_ROW);
    }

    static String dimensionName(String id) {
        String path = id.substring(Math.max(id.lastIndexOf(':'), id.lastIndexOf('/')) + 1);
        String name = Arrays.stream(path.split("_")).filter(word -> !word.isEmpty())
                .map(word -> Character.toUpperCase(word.charAt(0)) + word.substring(1)).collect(Collectors.joining(" "));
        return name.isEmpty() ? "Unknown dimension" : name;
    }

    // Keeps the selection while refreshes reorder the groups.
    private Group selected() {
        Group selected = groups.stream().filter(group -> group.key().equals(selectedKey)).findFirst().orElse(groups.getFirst());
        select(selected);
        return selected;
    }

    private void select(Group group) {
        if (!group.key().equals(selectedKey)) {
            selectedKey = group.key();
            blockPage = 0;
        }
    }

    private void list(BetterUiScreen s, Layout layout, Group selected) {
        Rect area = layout.list();
        int pages = pages(groups.size(), ROWS);
        groupPage = Math.min(groupPage, pages - 1);
        int y = area.y();
        for (Group group : page(groups, groupPage, ROWS)) {
            row(s, group, group == selected, new Rect(area.x(), y, area.width(), layout.rowHeight()));
            y += layout.rowHeight() + ROW_GAP;
        }
        if (pages > 1) {
            pager(s, area.x(), area.bottom() - BUTTON, area.width(), groupPage, pages, page -> groupPage = page);
        }
    }

    private void row(BetterUiScreen s, Group group, boolean selected, Rect area) {
        if (selected) {
            s.fill(area.x(), area.y(), area.width(), area.height(), UiPalette.HOVER);
            s.fill(area.x(), area.y(), 2, area.height(), UiPalette.CYAN);
        } else {
            s.card(area.x(), area.y(), area.width(), area.height());
        }
        int icon = area.height() >= LARGE_ICON_ROW ? LARGE_ICON : SMALL_ICON;
        int x = area.x() + icon(s, group, area.x() + 5, area.y() + (area.height() - icon) / 2, icon) + 5;
        int inner = area.right() - 6 - x;
        int spread = Math.clamp((area.height() - MIN_ROW) / 6, 0, 3);
        int content = group.isUnusedBan() ? 8 : 25 + 2 * spread;
        int y = area.y() + (area.height() - content) / 2;
        s.hit(area.x(), area.y(), area.width(), area.height(), () -> select(group));
        HubContent.pair(s, group.name(), UiPalette.TEXT, group.tag(), group.fraction() >= 1 ? UiPalette.RED : UiPalette.TEXT, x, y, inner);
        if (group.isUnusedBan()) {
            return;
        }
        Usage own = group.own();
        Usage team = group.team();
        HubContent.pair(s, own == null ? "" : own.brief(), own == null ? UiPalette.MUTED : own.color(UiPalette.MUTED),
                team == null ? "" : team.brief(), team == null ? UiPalette.MUTED : team.color(UiPalette.MUTED), x, y + 10 + spread, inner);
        Usage nearest = group.nearest();
        if (nearest != null && nearest.capped()) {
            s.bar(x, y + 21 + 2 * spread, inner, nearest.fraction(), nearest.color(UiPalette.CYAN));
        }
    }

    private void detail(BetterUiScreen s, Group group, Rect area) {
        int x = area.x() + PAD;
        int inner = area.width() - 2 * PAD;
        int y = area.y() + PAD;
        s.card(area.x(), area.y(), area.width(), area.height());

        int icon = area.height() >= ROOMY_DETAIL ? LARGE_ICON : SMALL_ICON;
        int text = icon(s, group, x, y, icon);
        Usage nearest = group.nearest();
        s.text(group.name(), x + text, y + icon / 2 - 10, inner - text, UiPalette.TEXT);
        s.text(group.status(), x + text, y + icon / 2 + 2, inner - text, nearest == null ? UiPalette.MUTED : nearest.color(UiPalette.MUTED));
        y += icon + PAD;

        if (group.isUnusedBan() && !group.missesBlocks()) {
            return;
        }
        List<Usage> usages = group.isUnusedBan() ? List.of() : group.usages();
        int columns = inner >= METER_COLUMNS ? Math.max(1, usages.size()) : 1;
        int meter = (inner - GAP * (columns - 1)) / columns;
        for (int i = 0; i < usages.size(); i++) {
            meter(s, usages.get(i), x + i % columns * (meter + GAP), y + i / columns * METER, meter);
        }
        y += Math.ceilDiv(usages.size(), columns) * METER;

        s.fill(x, y, inner, 1, UiPalette.BORDER);
        HubContent.pair(s, group.blocksTitle(), UiPalette.TEXT, group.blocksCount(), UiPalette.MUTED, x, y + 7, inner);
        blocks(s, group, new Rect(x, y + HEADING, inner, area.bottom() - PAD - y - HEADING));
    }

    private static void meter(BetterUiScreen s, Usage usage, int x, int y, int width) {
        HubContent.pair(s, usage.label(), UiPalette.MUTED, usage.text(), usage.color(UiPalette.TEXT), x, y, width);
        if (usage.capped()) {
            s.bar(x, y + 11, width, usage.fraction(), usage.color(UiPalette.CYAN));
        }
    }

    private void blocks(BetterUiScreen s, Group group, Rect area) {
        List<Block> placed = group.placed();
        if (placed == null || placed.isEmpty()) {
            s.text(group.blocksNotice(), area.x(), area.y() + 2, area.width(), UiPalette.MUTED);
            if (group.missesBlocks()) {
                menuButton(s, area.x(), area.y() + 16, area.width());
            }
            return;
        }
        if (group.missesBlocks()) {
            menuButton(s, area.x(), area.bottom() - BUTTON, area.width());
            area = new Rect(area.x(), area.y(), area.width(), area.height() - BUTTON - ROW_GAP);
        }
        int perPage = blocksPerPage(area.height(), placed.size());
        int pages = pages(placed.size(), perPage);
        blockPage = Math.min(blockPage, pages - 1);
        int button = s.font().width("Highlight") + 10;
        int y = area.y();
        for (Block block : page(placed, blockPage, perPage)) {
            int text = area.width() - button - 8;
            if (y > area.y()) {
                s.fill(area.x(), y - 2, area.width(), 1, UiPalette.BORDER);
            }
            s.text(block.position(), area.x(), y + 2, text, UiPalette.TEXT);
            s.text(block.where(), area.x(), y + 12, text, UiPalette.MUTED);
            s.button(block.isTooFar() ? "Too far" : "Highlight", area.right() - button, y + 1, button, block.canHighlight(), () -> highlight(s, block));
            y += BLOCK_ROW;
        }
        if (pages > 1) {
            pager(s, area.x(), area.bottom() - BUTTON, area.width(), blockPage, pages, page -> blockPage = page);
        }
    }

    private static void menuButton(BetterUiScreen s, int x, int y, int width) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        boolean enabled = connection != null && HubContent.canOpen(connection.getCommands().getRoot(), Actions.Menu.BLOCK_LIMITS);
        s.button("Open Limits Menu", x, y, Math.min(width, 140), enabled, () -> s.action("menu", Actions.Menu.BLOCK_LIMITS.id()));
    }

    // The highlight is drawn in the world, so the screen makes way for it.
    private static void highlight(BetterUiScreen s, Block block) {
        s.action("limits_highlight", block.argument());
        s.onClose();
    }

    /** Returns the width the icon takes, which is nothing for a server that sends none. */
    private static int icon(BetterUiScreen s, Group group, int x, int y, int size) {
        if (group.icon().isEmpty()) {
            return 0;
        }
        s.icon(group.icon(), x, y, size);
        return size + 6;
    }

    private static void pager(BetterUiScreen s, int x, int y, int width, int page, int pages, IntConsumer open) {
        int button = Math.min(64, (width - 48) / 2);
        String label = page + 1 + " / " + pages;
        s.button("Previous", x, y, button, page > 0, () -> open.accept(page - 1));
        s.text(label, x + (width - s.font().width(label)) / 2, y + 7, width - 2 * button, UiPalette.MUTED);
        s.button("Next", x + width - button, y, button, page < pages - 1, () -> open.accept(page + 1));
    }

    private static int notice(BetterUiScreen s, String message, int width, int height) {
        s.card(0, 0, width, height);
        int text = Math.min(width - 2 * PAD, s.font().width(message));
        s.text(message, (width - text) / 2, (height - 8) / 2, text, UiPalette.MUTED);
        return height;
    }
}
