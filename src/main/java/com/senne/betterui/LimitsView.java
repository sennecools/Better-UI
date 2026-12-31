package com.senne.betterui;

import com.google.gson.JsonObject;
import com.mojang.math.Axis;
import com.senne.betterui.HubLayout.Rect;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalDouble;
import java.util.function.IntConsumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** Composes Limits: a card with the places of every limited block, next to a map and the placed blocks of the selected one. */
final class LimitsView {
    static final int GAP = Ui.NORMAL;
    static final int ROW_GAP = Ui.SMALL;
    static final int ROWS = 4;
    static final int MIN_ROW = 54;
    static final int MIN_DETAIL = 189;
    static final int SIDE_BY_SIDE = 340;
    static final int MAP = 190;
    static final int BLOCK_ROW = 48;
    static final String OPEN_MENU = "Open Limits Menu";
    private static final int MIN_DETAIL_WIDTH = 200;
    private static final int ROOMY_DETAIL = 300;
    private static final int MAX_ROW = 78;
    private static final int BAN_ROW = 52;
    private static final int ROOMY_ROW = 70;
    private static final int ROOMY_CARD = 200;
    private static final int MAX_BLOCK_ROW = 62;
    private static final int ROOMY_BLOCK_ROW = 56;

    private static final int PAD = Ui.NORMAL;
    private static final int LARGE_PAD = Ui.WIDE;
    private static final int SPACE = Ui.NORMAL;
    private static final int GLYPH = 8;
    private static final int LINE = 11;
    private static final int ITEM = 16;
    private static final int TITLE = 14;
    private static final int STATUS = 32;
    private static final int FOOT = Ui.Button.SMALL.height;
    private static final int SHOW_WIDTH = 84;
    private static final int MAX_SHOW_WIDTH = 100;
    private static final int NUMBER = 10;

    private static final int MAX_PLACE = 30;
    private static final int MIN_PLACE = 20;
    private static final int PLACE_GAP = 6;
    private static final int MIN_PLACE_GAP = 4;
    private static final int MAX_PIECES = 40;
    private static final int MIN_PIECE = 3;
    private static final int PIECE_HEIGHT = 10;
    private static final int PICTURE = 48;
    private static final int OVER_ITEM_Z = 200;
    private static final float STRIKE = 1.9F;
    private static final float DIM = 0.65F;
    private static final int SHADE = MenuPainter.alpha(UiPalette.BACKDROP, 0xC0);

    private static final double WARNING = 0.75;
    private static final String YOU = "You";
    // Better-Limits refuses to highlight blocks beyond this distance.
    private static final int HIGHLIGHT_RANGE = 256;

    /** The pages of the list stand at the bottom right of the page; without other pages there is no such row. */
    record Layout(Rect list, Rect detail, @Nullable Rect pager, int rows, int rowHeight, int height) {
        /** Fills the visible height; a smaller screen gets fewer cards per page, and the narrowest one stacks both panes. */
        static Layout of(int width, int viewportHeight, int groups) {
            boolean stacked = width < SIDE_BY_SIDE;
            int room = stacked ? viewportHeight : Math.max(viewportHeight, MIN_DETAIL);
            PageFrame.Size size = PageFrame.of(new Rect(0, 0, width, room)).size();
            int foot = size.foot + size.gap;
            int least = stacked ? 2 : 3;
            int all = Math.clamp((room + ROW_GAP) / (MIN_ROW + ROW_GAP), least, ROWS);
            int rows = groups <= all ? all : Math.clamp((room - foot + ROW_GAP) / (MIN_ROW + ROW_GAP), least, ROWS);
            int shown = Math.min(groups, rows);
            int needed = shown * (MIN_ROW + ROW_GAP) - ROW_GAP;
            if (groups <= rows) {
                foot = 0;
            }
            if (stacked) {
                int top = needed + foot;
                Rect below = new Rect(0, top + GAP, width, Math.max(MIN_DETAIL, viewportHeight));
                return new Layout(new Rect(0, 0, width, needed), below,
                        foot == 0 ? null : new PageFrame(new Rect(0, 0, width, top), size).pager(), rows, MIN_ROW, below.bottom());
            }
            int height = Math.max(room, Math.max(needed, MIN_DETAIL) + foot);
            int body = height - foot;
            int detail = Math.max(MIN_DETAIL_WIDTH, width * 10 / 21);
            int rowHeight = Math.min(MAX_ROW, (body + ROW_GAP) / shown - ROW_GAP);
            return new Layout(new Rect(0, 0, width - GAP - detail, body), new Rect(width - detail, 0, detail, body),
                    foot == 0 ? null : new PageFrame(new Rect(0, 0, width, height), size).pager(), rows, rowHeight, height);
        }
    }

    /** Where the parts of the detail stand. Only the room decides, so a page keeps its size whatever the blocks are. */
    record Pane(int pad, Rect map, Rect blocks, int perPage) {
        static Pane of(Rect area) {
            int pad = area.width() >= ROOMY_DETAIL ? LARGE_PAD : PAD;
            int others = 2 * pad + TITLE + ROW_GAP + FOOT + SPACE + STATUS;
            int room = Math.min(area.width() - 2 * pad - GAP - SHOW_WIDTH, Math.max(2 * BLOCK_ROW, area.height() - others));
            int side = Math.min(MAP, room);
            int perPage = Math.clamp((side + 2) / BLOCK_ROW, 2, 3);
            Rect map = new Rect(area.x() + pad, area.y() + pad + TITLE, side, side);
            int x = map.right() + GAP;
            return new Pane(pad, map, new Rect(x, map.y(), area.right() - pad - x, Math.max(side, perPage * BLOCK_ROW)), perPage);
        }

        int blockRow() {
            return Math.min(MAX_BLOCK_ROW, blocks.height() / perPage);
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

        double left() {
            return limit - used;
        }

        int color(int neutral) {
            return fraction() >= 1 ? UiPalette.RED : neutral;
        }

        /** The same numbers from long to short. */
        List<String> texts() {
            String count = HubData.amount(used);
            String sentence = capped() ? count + " of " + HubData.amount(limit) : count;
            String brief = label + " " + (capped() ? count + "/" + HubData.amount(limit) : count);
            return label.equals(YOU) ? List.of(label + " placed " + sentence, label + " " + sentence, brief) : List.of(label + " " + sentence, brief);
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

        /** The distance, or for a block in another dimension the name of that dimension. */
        String place() {
            if (distance.isEmpty()) {
                return dimensionName(dimension);
            }
            long blocks = Math.round(distance.getAsDouble());
            return blocks == 1 ? "1 block" : HubData.amount(blocks) + " blocks";
        }

        String where() {
            String place = place() + (isTooFar() ? " (max " + HIGHLIGHT_RANGE + ")" : "");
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

        List<String> tip() {
            Stream<String> advice = isTooFar() ? Stream.of("Come within " + HIGHLIGHT_RANGE + " blocks to show it")
                    : distance.isEmpty() && !dimension.isEmpty() ? Stream.of("Go to " + dimensionName(dimension) + " to show it") : Stream.of();
            return Stream.concat(Stream.of(position(), where()), advice).toList();
        }
    }

    /** Without block positions from the server, {@code placed} is null; without a known item, the icon is empty. */
    record Group(String key, String name, ItemStack icon, @Nullable Usage own, @Nullable Usage team, @Nullable List<Block> placed) {
        List<Usage> usages() {
            return Stream.of(own, team).filter(Objects::nonNull).toList();
        }

        /** What the places of the card stand for: your own limit, or your team's when you have none. */
        @Nullable
        Usage places() {
            return usages().stream().filter(Usage::capped).findFirst().orElse(null);
        }

        /** The limit with the least room, which decides whether another block can be placed; yours when both have as much. */
        @Nullable
        private Usage nearest() {
            return usages().stream().filter(Usage::capped).min(Comparator.comparingDouble(Usage::left)).orElse(null);
        }

        double fraction() {
            return usages().stream().mapToDouble(Usage::fraction).max().orElse(-1);
        }

        private double urgency() {
            return isUnusedBan() ? -0.5 : fraction();
        }

        boolean inUse() {
            return usages().stream().anyMatch(usage -> usage.used() > 0);
        }

        String status() {
            if (usages().isEmpty()) {
                return "Usage is not available";
            }
            Usage nearest = nearest();
            if (nearest == null) {
                return "No limit";
            }
            if (isForbidden()) {
                return "Cannot be placed on this server";
            }
            if (fraction() >= 1) {
                return own != null && own.fraction() >= 1 ? "Your limit is reached" : "Your team's limit is reached";
            }
            if (nearest.left() == 1) {
                return nearest == own ? "One more and you are full" : "One more and your team is full";
            }
            return HubData.amount(nearest.left()) + " more can be placed";
        }

        /** What still fits, as short as possible. */
        String tag() {
            Usage nearest = nearest();
            if (nearest == null) {
                return usages().isEmpty() ? "" : "No limit";
            }
            if (isForbidden()) {
                return "Not allowed";
            }
            double left = nearest.left();
            return left < 0 ? HubData.amount(-left) + " too many" : left == 0 ? "Full" : HubData.amount(left) + " left";
        }

        int color() {
            double fraction = fraction();
            return fraction >= 1 ? UiPalette.RED : fraction >= WARNING ? UiPalette.ORANGE : fraction >= 0 ? UiPalette.GREEN : UiPalette.MUTED;
        }

        /** How to get a free place again, from long to short; empty while there is room or when nothing helps. */
        List<String> advice() {
            Usage nearest = nearest();
            if (nearest == null || isForbidden() || nearest.left() > 1 || nearest.used() <= 0) {
                return List.of();
            }
            String count = nearest.left() >= 0 ? "one" : HubData.amount(1 - nearest.left());
            // A teammate's block takes no place of your own limit.
            return nearest == own ? List.of("Break " + count + " of yours to free a place", "Break " + count + " of yours")
                    : List.of("Break " + count + " to free a place", "Break " + count);
        }

        /** Your own and your team's numbers in one line, from long to short. */
        List<String> summary() {
            if (own == null || team == null) {
                return usages().stream().flatMap(usage -> usage.texts().stream()).toList();
            }
            List<String> mine = own.texts();
            List<String> ours = team.texts();
            return List.of(mine.get(0) + " · " + ours.get(0), mine.get(1) + " · " + ours.get(0), mine.get(2) + " · " + ours.get(1));
        }

        /** Forbidden for everyone with nothing placed, so usage would only repeat the status. */
        boolean isUnusedBan() {
            return !usages().isEmpty() && usages().stream().allMatch(usage -> usage.limit() == 0) && !inUse() && (placed == null || placed.isEmpty());
        }

        boolean isForbidden() {
            return usages().stream().anyMatch(usage -> usage.limit() == 0);
        }

        /** Asks after the blocks when the name is a plural, else only names them. */
        List<String> titles() {
            if (placed == null || placed.isEmpty() || !name.endsWith("s") || name.endsWith("ss")) {
                return List.of(name);
            }
            // "Hoppers" is a word in the question, but "AE2 Drives" keeps its own capitals.
            String rest = name.substring(1);
            boolean word = rest.equals(rest.toLowerCase(Locale.ROOT));
            return List.of("Where are your " + (word ? name.toLowerCase(Locale.ROOT) : name) + "?", name);
        }

        /** How many blocks are listed, from long to short. */
        List<String> blocksCounts() {
            if (placed == null || placed.isEmpty()) {
                return List.of();
            }
            String listed = HubData.amount(placed.size());
            if (!isPartial()) {
                return List.of(listed + " placed", listed);
            }
            String part = listed + " of " + HubData.amount(team.used());
            return List.of("Nearest " + part, part);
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

    private final AreaMap map = new AreaMap();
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
        Motion.section(groupPage);
        Group selected = selected();
        Layout layout = Layout.of(width, height, groups.size());
        list(s, layout, selected);
        try (Motion.Scope in = Motion.enter(s.graphics(), layout.detail(), 1)) {
            detail(s, selected, layout.detail());
        }
        return layout.height();
    }

    void leave() {
        map.close();
    }

    /** Nearest to a cap first, then in the server's order; after them what nobody can place, and unlimited groups last. */
    static List<Group> groups(@Nullable JsonObject limits) {
        List<Group> result = new ArrayList<>();
        Map<String, Integer> copies = new HashMap<>();
        for (JsonObject group : HubData.objects(limits, "groups")) {
            String name = HubData.string(group, "name");
            List<Block> placed = group.has("placed") && group.get("placed").isJsonArray()
                    ? HubData.objects(group, "placed").stream().map(Block::of).filter(Objects::nonNull).toList() : null;
            // Names are not unique in Better-Limits, and the snapshot has no other id.
            String key = name + "#" + copies.merge(name, 1, Integer::sum);
            result.add(new Group(key, name.isEmpty() ? "Unnamed limit" : name, icon(HubData.string(group, "icon")),
                    Usage.of(YOU, group, "count", "limit"), Usage.of("Team", group, "teamCount", "teamLimit"), placed));
        }
        result.sort(Comparator.comparingDouble(Group::urgency).reversed().thenComparing(group -> !group.inUse()));
        return result;
    }

    private static ItemStack icon(String id) {
        ResourceLocation item = id.isEmpty() ? null : ResourceLocation.tryParse(id);
        return item == null ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.get(item));
    }

    static int pages(int count, int perPage) {
        return Math.max(1, Math.ceilDiv(count, perPage));
    }

    static <T> List<T> page(List<T> entries, int page, int perPage) {
        return entries.subList(page * perPage, Math.min(entries.size(), (page + 1) * perPage));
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
        int pages = pages(groups.size(), layout.rows());
        groupPage = Math.min(groupPage, pages - 1);
        int y = area.y();
        int index = 0;
        for (Group group : page(groups, groupPage, layout.rows())) {
            int height = group.isUnusedBan() ? Math.min(BAN_ROW, layout.rowHeight()) : layout.rowHeight();
            Rect row = new Rect(area.x(), y, area.width(), height);
            try (Motion.Scope in = Motion.card(s.graphics(), row, Math.min(index++, 3), s.pointed(row))) {
                card(s, group, group == selected, row);
            }
            y += height + ROW_GAP;
        }
        if (layout.pager() != null) {
            pager(s, layout.pager(), "limits", groupPage, pages, page -> groupPage = page);
        }
    }

    private void card(BetterUiScreen s, Group group, boolean selected, Rect area) {
        GuiGraphics g = s.graphics();
        Ui.card(g, area, selected ? Ui.State.CHOSEN : group.isForbidden() ? Ui.State.STOPPED : Ui.State.PLAIN, s.pointed(area));
        Stream<String> state = Stream.concat(Stream.of(group.status()), group.isUnusedBan() ? Stream.of() : group.usages().stream().map(usage -> usage.texts().getFirst()));
        s.hit(area, group.name(), Stream.concat(state, selected ? Stream.of("Selected") : Stream.of()).toList(), () -> select(group));

        int pad = area.width() >= ROOMY_CARD ? LARGE_PAD : PAD;
        float hover = Motion.hover(area, s.pointed(area));
        if (group.isForbidden()) {
            ban(s, group, area, pad, hover);
            return;
        }
        boolean roomy = area.height() >= ROOMY_ROW;
        int inner = area.width() - 2 * pad;
        int x = area.x() + pad;
        int y = area.y() + (roomy ? 10 : 7);
        String tag = group.tag();
        int tagWidth = s.font().width(tag);
        text(s, group.name(), x, y, tag.isEmpty() ? inner : inner - tagWidth - SPACE, UiPalette.TEXT);
        text(s, tag, x + inner - tagWidth, y, tagWidth, group.color());

        int bottom = area.bottom() - (roomy ? 15 : 13);
        int top = y + (roomy ? 15 : 11);
        places(s, group, new Rect(x, top, inner, Math.min(MAX_PLACE, bottom - (roomy ? 5 : 3) - top)), hover);
        usage(s, group, x, bottom, inner);
    }

    /** One line through the picture says it all; numbers only follow when somebody still has such a block or another limit. */
    private static void ban(BetterUiScreen s, Group group, Rect area, int pad, float hover) {
        int size = ITEM * 3 / 2;
        int x = area.x() + pad;
        if (!group.icon().isEmpty()) {
            int middle = area.y() + area.height() / 2;
            try (Motion.Scope tilt = Motion.lively(s.graphics(), x + size / 2F + 2, middle, hover)) {
                struck(s, group.icon(), x + size / 2 + 2, middle, size);
            }
            x += size + 2 * SPACE;
        }
        int room = area.right() - pad - x;
        boolean numbers = !group.isUnusedBan();
        int y = area.y() + (area.height() - (numbers ? 2 : 1) * LINE - GLYPH) / 2;
        text(s, group.name(), x, y, room, UiPalette.TEXT);
        String status = Ui.fitting(s.font(), List.of(group.status(), "Cannot be placed here", "Not allowed"), room);
        text(s, status, x, y + LINE, room, UiPalette.RED);
        if (numbers) {
            usage(s, group, x, y + 2 * LINE, room);
        }
    }

    /** Every allowed block is one place, filled or empty; a limit with more places than fit is a bar. */
    private static void places(BetterUiScreen s, Group group, Rect band, float hover) {
        GuiGraphics g = s.graphics();
        Usage usage = group.places();
        ItemStack icon = group.icon();
        if (usage == null) {
            if (!icon.isEmpty()) {
                picture(s, new Rect(band.x(), band.y(), band.height(), band.height()), icon, group.inUse(), hover);
            }
            return;
        }
        int limit = (int) Math.min(usage.limit(), Integer.MAX_VALUE);
        int filled = (int) Math.min(usage.used(), limit);
        if (!icon.isEmpty() && limit <= (band.width() + MIN_PLACE_GAP) / (MIN_PLACE + MIN_PLACE_GAP)) {
            int size = Math.min(band.height(), (band.width() + MIN_PLACE_GAP) / limit - MIN_PLACE_GAP);
            int gap = limit == 1 ? 0 : Math.min(PLACE_GAP, (band.width() - limit * size) / (limit - 1));
            for (int i = 0; i < limit; i++) {
                Rect place = new Rect(band.x() + i * (size + gap), band.y(), size, size);
                ShopArt.place(g, s.font(), place, icon, i < filled);
                if (usage.left() < 0) {
                    ShopArt.panel(g, place, 0, UiPalette.RED);
                }
            }
            return;
        }
        int x = band.x();
        if (!icon.isEmpty()) {
            picture(s, new Rect(x, band.y(), band.height(), band.height()), icon, usage.used() > 0, hover);
            x += band.height() + SPACE;
        }
        Rect bar = new Rect(x, band.y() + (band.height() - PIECE_HEIGHT) / 2, band.right() - x, PIECE_HEIGHT);
        int color = usage.fraction() >= 1 ? UiPalette.RED : usage.fraction() >= WARNING ? UiPalette.ORANGE : UiPalette.CYAN;
        if (limit <= MAX_PIECES && bar.width() >= MIN_PIECE * limit) {
            int shown = Math.round(Motion.fill("limit " + group.key(), filled / (double) limit) * limit);
            ShopArt.pieces(g, bar, shown, limit, color);
        } else {
            ShopArt.bar(g, bar, usage.fraction(), color);
        }
    }

    private static void picture(BetterUiScreen s, Rect place, ItemStack icon, boolean filled, float hover) {
        try (Motion.Scope tilt = Motion.lively(s.graphics(), place.x() + place.width() / 2F, place.y() + place.height() / 2F, hover)) {
            ShopArt.place(s.graphics(), s.font(), place, icon, filled);
        }
    }

    /** Yours on the left and your team's on the right, both as long as they fit together. */
    private static void usage(BetterUiScreen s, Group group, int x, int y, int room) {
        Font font = s.font();
        Usage own = group.own();
        Usage team = group.team();
        for (String right : team == null ? List.of("") : team.texts()) {
            int width = font.width(right);
            String left = own == null ? "" : Ui.fitting(font, own.texts(), right.isEmpty() ? room : room - width - SPACE);
            if (own == null || !left.isEmpty()) {
                text(s, left, x, y, room, own == null ? 0 : own.color(UiPalette.MUTED));
                text(s, right, x + room - Math.min(room, width), y, room, team == null ? 0 : team.color(UiPalette.MUTED));
                return;
            }
        }
        text(s, Ui.fitting(font, own.texts(), room), x, y, room, own.color(UiPalette.MUTED));
    }

    private void detail(BetterUiScreen s, Group group, Rect area) {
        GuiGraphics g = s.graphics();
        Font font = s.font();
        Pane pane = Pane.of(area);
        int x = pane.map().x();
        int inner = pane.blocks().right() - x;
        Ui.card(g, area, Ui.State.PLAIN, false);
        String count = Ui.fitting(font, group.blocksCounts(), inner / 2);
        int titleRoom = count.isEmpty() ? inner : inner - font.width(count) - SPACE;
        String title = Ui.fitting(font, group.titles(), titleRoom);
        int top = area.y() + pane.pad() - 2;
        text(s, title.isEmpty() ? group.name() : title, x, top, titleRoom, UiPalette.TEXT);
        text(s, count, x + inner - font.width(count), top, inner, UiPalette.MUTED);

        List<Block> placed = group.placed();
        int pages = 1;
        if (placed == null || placed.isEmpty()) {
            nothing(s, group, new Rect(x, pane.map().y(), inner, pane.blocks().height()));
        } else {
            pages = pages(placed.size(), pane.perPage());
            blockPage = Math.min(blockPage, pages - 1);
            blocks(s, group, page(placed, blockPage, pane.perPage()), pane);
        }

        Rect band = new Rect(x, pane.blocks().bottom() + ROW_GAP, inner, FOOT);
        if (group.missesBlocks()) {
            menuButton(s, new Rect(x, band.y(), pages > 1 ? pane.map().width() : Math.min(inner, MAP), FOOT));
        }
        if (pages > 1) {
            int width = Math.min(PageFrame.PAGER, pane.blocks().width());
            pager(s, new Rect(pane.blocks().right() - width, band.y(), width, FOOT), "blocks", blockPage, pages, page -> blockPage = page);
        }
        boolean used = group.missesBlocks() || pages > 1;
        status(s, group, new Rect(x, used ? band.bottom() + SPACE : pane.blocks().bottom() + 2 * SPACE, inner, STATUS), pane.pad() == LARGE_PAD);
    }

    /** What to know about the selected limit, with the way to a free place or else the numbers. */
    private static void status(BetterUiScreen s, Group group, Rect area, boolean roomy) {
        Font font = s.font();
        int size = ITEM * (roomy ? 4 : 3) / 2;
        int x = area.x();
        if (!group.icon().isEmpty()) {
            ShopArt.item(s.graphics(), font, group.icon(), x, area.y() + (area.height() - size) / 2, (float) size / ITEM, 0, 0);
            x += size + GAP;
        }
        int room = area.right() - x;
        List<String> lines = Ui.wrap(font, group.status(), room, 2);
        List<String> below = group.isUnusedBan() ? List.of() : group.advice().isEmpty() ? group.summary() : group.advice();
        String note = Ui.fitting(font, below, room);
        int y = area.y() + (area.height() - (lines.size() + (note.isEmpty() ? 0 : 1) - 1) * LINE - GLYPH) / 2;
        for (String line : lines) {
            text(s, line, x, y, room, group.fraction() >= 1 ? UiPalette.RED : UiPalette.TEXT);
            y += LINE;
        }
        text(s, note, x, y, room, UiPalette.MUTED);
    }

    /** In place of the map and the blocks, when there is nothing to point at. */
    private static void nothing(BetterUiScreen s, Group group, Rect area) {
        GuiGraphics g = s.graphics();
        String notice = group.isUnusedBan() && !group.missesBlocks() ? "" : group.blocksNotice();
        ShopArt.panel(g, area, UiPalette.BACKDROP, 0);
        boolean pictured = !group.icon().isEmpty();
        int height = (pictured ? PICTURE : 0) + (notice.isEmpty() ? 0 : GLYPH) + (pictured && !notice.isEmpty() ? SPACE : 0);
        int y = area.y() + (area.height() - height) / 2;
        if (pictured) {
            int middle = area.x() + area.width() / 2;
            if (group.isForbidden()) {
                struck(s, group.icon(), middle, y + PICTURE / 2, PICTURE);
            } else {
                ShopArt.item(g, s.font(), group.icon(), middle - PICTURE / 2, y, (float) PICTURE / ITEM, group.inUse() ? 0 : DIM, UiPalette.BACKDROP);
            }
            y += PICTURE + SPACE;
        }
        centered(s, notice, area, y, UiPalette.MUTED);
    }

    private void blocks(BetterUiScreen s, Group group, List<Block> shown, Pane pane) {
        if (AreaMap.available(shown)) {
            map.draw(s, pane.map(), shown, group.icon());
        } else {
            elsewhere(s, shown, pane.map());
        }
        int y = pane.blocks().y();
        for (int i = 0; i < shown.size(); i++) {
            block(s, shown.get(i), i + 1, new Rect(pane.blocks().x(), y, pane.blocks().width(), pane.blockRow()));
            y += pane.blockRow();
        }
    }

    /** Without a map of these blocks, the landscape of their dimension tells where to go. */
    private static void elsewhere(BetterUiScreen s, List<Block> shown, Rect area) {
        GuiGraphics g = s.graphics();
        List<String> dimensions = shown.stream().filter(block -> block.distance().isEmpty()).map(Block::dimension).distinct().toList();
        ShopArt.panel(g, area, UiPalette.BACKDROP, 0);
        if (dimensions.isEmpty()) {
            centered(s, "Too far for the map", area, area.y() + (area.height() - GLYPH) / 2, UiPalette.MUTED);
            return;
        }
        ResourceLocation dimension = ResourceLocation.tryParse(dimensions.getFirst());
        Scenery.draw(g, dimension == null ? Scenery.Kind.OTHER : Scenery.Kind.of(dimension), area);
        Rect strip = new Rect(area.x(), area.y() + (area.height() - STATUS) / 2, area.width(), STATUS);
        g.fill(strip.x(), strip.y(), strip.right(), strip.bottom(), SHADE);
        centered(s, dimensions.size() == 1 ? dimensionName(dimensions.getFirst()) : "Other dimensions", strip, strip.y() + 7, UiPalette.TEXT);
        centered(s, Ui.fitting(s.font(), List.of("No map from here", "No map"), strip.width()), strip, strip.y() + 7 + LINE, UiPalette.MUTED);
    }

    /** The number is the one on the map; the button is only for a block that Better-Limits can highlight from here. */
    private static void block(BetterUiScreen s, Block block, int number, Rect area) {
        GuiGraphics g = s.graphics();
        Font font = s.font();
        boolean near = block.canHighlight();
        boolean roomy = area.height() >= ROOMY_BLOCK_ROW;
        int line = roomy ? LINE : LINE - 1;
        int y = area.y() + 1;
        ShopArt.panel(g, new Rect(area.x(), area.y(), NUMBER, NUMBER), near ? UiPalette.CYAN : UiPalette.MUTED, 0);
        ShopArt.text(g, font, Integer.toString(number), area.x() + 3, y, 1, UiPalette.BACKDROP);
        text(s, block.place(), area.x() + NUMBER + 5, y, area.width() - NUMBER - 5, UiPalette.TEXT);
        y += line;
        List<String> position = position(font, block, area.width());
        boolean wrapped = position.size() > 1;
        int top = roomy && wrapped ? y - 2 : y;
        for (String part : position) {
            ShopArt.text(g, font, part, area.x(), top, 1, UiPalette.MUTED);
            top += roomy ? LINE - 2 : line;
        }
        int lower = roomy && wrapped ? 4 : 0;
        if (wrapped && !roomy) {
            // The second line stands in the place of the owner, who is in the tooltip as well.
            y += line;
        } else if (block.owner().isEmpty()) {
            y += lower;
        } else {
            y += line;
            text(s, block.owner(), area.x(), y + lower, area.width(), UiPalette.MUTED);
        }
        Rect button = new Rect(area.x(), y + line + (roomy ? 1 : 0), Math.min(area.width(), MAX_SHOW_WIDTH), Ui.Button.SMALL.height);
        List<String> labels = near ? List.of("Show it", "Show") : List.of(block.isTooFar() ? "Too far" : "Not here");
        Ui.button(g, font, button, ShopArt.Icon.EYE, labels, near ? ShopArt.Look.QUIET : ShopArt.Look.OFF, near && s.pointed(button));
        if (near) {
            s.hit(new Rect(area.x(), area.y(), area.width(), button.y() - area.y()), "", block.tip(), null);
            s.hit(button, "Show block " + number, block.tip(), () -> highlight(s, block));
        } else {
            s.hit(new Rect(area.x(), area.y(), area.width(), button.bottom() - area.y()), "Block " + number, block.tip(), null);
        }
    }

    /** Never cut: on one line, else on two, and left to the tooltip when even those are too narrow. */
    private static List<String> position(Font font, Block block, int room) {
        return Stream.of(List.of(block.position()), List.of(block.x() + ", " + block.y() + ",", Integer.toString(block.z())),
                        List.of(block.x() + ",", block.y() + ", " + block.z()))
                .filter(lines -> lines.stream().allMatch(line -> font.width(line) <= room)).findFirst().orElse(List.of());
    }

    // The highlight is drawn in the world, so the screen makes way for it.
    private static void highlight(BetterUiScreen s, Block block) {
        s.action("limits_highlight", block.argument());
        s.onClose();
    }

    private static void menuButton(BetterUiScreen s, Rect area) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        boolean enabled = connection != null && HubContent.canOpen(connection.getCommands().getRoot(), Actions.Menu.BLOCK_LIMITS);
        Ui.button(s.graphics(), s.font(), area, null, List.of(OPEN_MENU, "Limits Menu", "Menu"),
                enabled ? ShopArt.Look.QUIET : ShopArt.Look.OFF, enabled && s.pointed(area));
        s.hit(area, OPEN_MENU, List.of(enabled ? "Lists every placed block" : "Not available on this server"),
                enabled ? () -> s.action("menu", Actions.Menu.BLOCK_LIMITS.id()) : null);
    }

    private static void pager(BetterUiScreen s, Rect strip, String what, int page, int pages, IntConsumer open) {
        Rect previous = PageFrame.previous(strip);
        Rect next = PageFrame.next(strip);
        Ui.pager(s.graphics(), s.font(), strip, page + 1 + " / " + pages, page > 0, page < pages - 1, s.pointed(previous), s.pointed(next));
        arrow(s, previous, "Previous " + what, page > 0, page - 1, pages, open);
        arrow(s, next, "Next " + what, page < pages - 1, page + 1, pages, open);
    }

    // At the last page the arrow stays a target, so the keyboard does not lose its place.
    private static void arrow(BetterUiScreen s, Rect area, String label, boolean enabled, int target, int pages, IntConsumer open) {
        s.hit(area, label, List.of(enabled ? "Page " + (target + 1) + " of " + pages : "No more pages"), enabled ? () -> open.accept(target) : null);
    }

    /** The picture around its middle with a line through it. */
    private static void struck(BetterUiScreen s, ItemStack stack, int cx, int cy, int size) {
        GuiGraphics g = s.graphics();
        ShopArt.item(g, s.font(), stack, cx - size / 2, cy - size / 2, (float) size / ITEM, 0, 0);
        int half = Math.round(size * STRIKE / 2);
        g.pose().pushPose();
        g.pose().translate(cx, cy, OVER_ITEM_Z);
        g.pose().mulPose(Axis.ZP.rotationDegrees(-45));
        g.fill(-half, -1, half, 2, UiPalette.RED);
        g.pose().popPose();
    }

    private static int notice(BetterUiScreen s, String message, int width, int height) {
        Rect area = new Rect(0, 0, width, height);
        try (Motion.Scope in = Motion.enter(s.graphics(), area, 0)) {
            Ui.card(s.graphics(), area, Ui.State.PLAIN, false);
            centered(s, message, area, (height - GLYPH) / 2, UiPalette.MUTED);
        }
        return height;
    }

    private static void centered(BetterUiScreen s, String value, Rect area, int y, int color) {
        int room = area.width() - 2 * MIN_PLACE_GAP;
        int width = Math.min(room, s.font().width(value));
        text(s, value, area.x() + (area.width() - width) / 2, y, room, color);
    }

    private static void text(BetterUiScreen s, String value, int x, int y, int room, int color) {
        String shown = Ui.fit(s.font(), value, room);
        if (!shown.isEmpty()) {
            ShopArt.text(s.graphics(), s.font(), shown, x, y, 1, color);
        }
    }
}
