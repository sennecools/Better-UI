package com.senne.betterui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopArt.Look;
import java.net.URI;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.Nullable;

/** LagWatch: how the whole server runs, kept apart from what the claims of this player cost. */
final class LagWatchView {
    static final int GAP = Ui.NORMAL;
    static final int SIDE_BY_SIDE = 480;
    static final int MAX_CAUSES = 5;
    static final int MIN_PLOT = 34;
    static final int MIN_RADIUS = 36;
    static final int MAX_RADIUS = 76;
    static final int ROW = 28;
    static final int SMALL_GROUND = 5;
    static final int LARGE_GROUND = 7;

    static final String SERVER = "The whole server";
    static final String GRAPH = "Tick graph";
    static final String VIEWER = "Web Viewer";
    static final String SCAN = "Scan My Base";
    static final String CHUNKS = "Your chunks";
    static final String TIP = "Best tip";
    static final String OVERLAY = "3D Lag Overlay";
    static final String SHOW = "Show in world: ";

    private static final double BUDGET = 50;
    private static final double METER_END = 100;
    private static final double HEAVY = 1000 / 15.0;
    private static final double NEAR_BUDGET = 40;
    private static final double CALM_SCALE = 60;
    private static final double SPIKE_SCALE = 100;
    private static final float ARC_GAP = 1;
    private static final int MAX_SLOT = 12;

    private static final int PAD = Ui.NORMAL;
    private static final int WIDE_PAD = Ui.WIDE;
    private static final int WIDE_CARD = 400;
    private static final int GLYPH = 8;
    private static final int LINE = Ui.LINE;
    private static final int ITEM = 16;
    private static final int BIG_HEIGHT = 320;
    private static final int BIG_WIDTH = 200;
    private static final int MIN_SERVER = 168;
    private static final int MAX_SERVER = 216;
    private static final int STRIP = 76;
    private static final int STRIP_RADIUS = 40;
    private static final int STRIP_TOP = 22;
    private static final int HISTORY = 26;
    private static final int PLOT_Y = 12;
    private static final int STACKED_PLOT = 60;
    private static final int SUMMARY_GAP = 9;

    private static final int SCAN_WIDTH = 100;
    private static final int MIN_ROWS = 162;
    private static final int MAX_ROWS = 190;
    private static final int MIN_MAP = 140;
    private static final int COLUMN_GAP = Ui.WIDE;
    private static final int MIN_PITCH = 30;
    private static final int MAX_PITCH = 44;
    private static final int ROW_TEXT = 35;
    private static final int STATE = 40;
    private static final int LARGE_STATE = 100;
    private static final int STATE_PICTURE = 48;
    private static final int TIP_FIXED = 22;
    private static final int TIP_GOAL = 54;
    private static final int TIP_PICTURE = 32;
    private static final int TIP_WITH_PICTURE = 300;
    private static final int NOTE = 16;
    private static final int MAX_CELL = 40;
    private static final int LEAST_COLUMN = 3;
    private static final int GROUND = 0xFF243049;
    private static final int LIMIT_LINE = 0xA0FF5C5C;

    private static final String SPYGLASS = "minecraft:spyglass";
    private static final Pattern TOGETHER = Pattern.compile("(.+) \\(([\\d,]{1,12}) together\\)");
    private static final Pattern COST = Pattern.compile("(\\d{1,9}(?:\\.\\d{1,6})?) ms/t\\b.*");

    @Nullable
    private Page page;

    /** The graph stands inside the server card, or in a history card of its own below the base when the page is narrow. */
    record Layout(Rect server, Rect base, Rect history, Rect graph) {
        static boolean stacked(int width) {
            return width < SIDE_BY_SIDE;
        }

        static int serverWidth(int width) {
            return stacked(width) ? width : Math.clamp(width / 3, MIN_SERVER, MAX_SERVER);
        }

        /** The base card before its height is known. */
        static Rect baseTop(int width) {
            int left = serverWidth(width) + GAP;
            return stacked(width) ? new Rect(0, STRIP + GAP, width, 0) : new Rect(left, 0, width - left, 0);
        }

        static Layout of(int width, int height, int summaryLines, int baseHeight) {
            Rect top = baseTop(width);
            if (stacked(width)) {
                Rect base = new Rect(0, top.y(), width, baseHeight);
                Rect graph = new Rect(PAD, base.bottom() + GAP + 2 * PAD + GLYPH, width - 2 * PAD, HISTORY + STACKED_PLOT + summaryHeight(summaryLines));
                Rect history = new Rect(0, base.bottom() + GAP, width, 3 * PAD + GLYPH + graph.height());
                return new Layout(new Rect(0, 0, width, STRIP), base, history, graph);
            }
            Meter meter = Meter.of(serverWidth(width), height, summaryLines);
            Rect server = new Rect(0, 0, serverWidth(width), meter.height());
            return new Layout(server, new Rect(top.x(), 0, top.width(), Math.max(height, baseHeight)), new Rect(0, server.bottom(), 0, 0), meter.graph());
        }

        int height() {
            return Stream.of(server, base, history).mapToInt(Rect::bottom).max().orElseThrow();
        }
    }

    /** The parts of the server card beside the base; the meter and the graph share the height that is left. */
    record Meter(boolean big, int cx, int cy, int radius, Rect graph, int height) {
        static int pad(int width, int height) {
            return height >= BIG_HEIGHT && width >= BIG_WIDTH ? WIDE_PAD : PAD;
        }

        static Meter of(int width, int height, int summaryLines) {
            int pad = pad(width, height);
            boolean big = pad == WIDE_PAD;
            int top = big ? 30 : 24;
            int texts = big ? 119 : 64;
            int bottom = big ? 10 : PAD;
            int fixed = top + texts + HISTORY + summaryHeight(summaryLines) + bottom;
            int radius = Math.clamp((height - fixed) * 3L / 5, MIN_RADIUS, Math.min(MAX_RADIUS, width / 2 - pad));
            int plot = Math.max(MIN_PLOT, height - fixed - radius);
            int cy = top + radius;
            Rect graph = new Rect(pad, cy + texts, width - 2 * pad, HISTORY + plot + summaryHeight(summaryLines));
            return new Meter(big, width / 2, cy, radius, graph, graph.bottom() + bottom);
        }
    }

    /** The parts of the base card; what is not there has no height. */
    record Body(int pad, Rect scan, Rect map, List<Rect> rows, Rect state, Rect divider, Rect tip, Rect overlay, Rect note, int height) {
        static int pad(int width) {
            return width >= WIDE_CARD ? WIDE_PAD : PAD;
        }

        /** A ground of 0 is no map, and no causes leave room for one message. */
        static Body of(Rect card, int height, int ground, int captions, int causes, int tipLines) {
            int pad = pad(card.width());
            int inner = card.width() - 2 * pad;
            int left = card.x() + pad;
            int top = pad == WIDE_PAD ? 38 : 36;
            int bottom = pad == WIDE_PAD ? 10 : PAD;
            boolean beside = ground > 0 && inner >= MIN_MAP + COLUMN_GAP + MIN_ROWS;
            int listWidth = beside ? Math.clamp(inner * 45L / 100, MIN_ROWS, MAX_ROWS) : inner;
            int mapWidth = beside ? inner - COLUMN_GAP - listWidth : inner;
            int map = ground == 0 ? 0 : mapHeight(mapWidth, ground, captions);
            int list = causes == 0 ? STATE : ROW + (causes - 1) * MIN_PITCH;
            int content = beside ? Math.max(map, list) : map == 0 ? list : list + GAP + map;
            int tip = tipLines == 0 ? 0 : TIP_FIXED + tipLines * LINE;

            int extra = Math.max(0, height - top - content - PAD - 1 - (tip == 0 ? 0 : PAD + tip) - PAD - Ui.Button.NORMAL.height - bottom);
            int note = extra >= NOTE ? NOTE : 0;
            int tipExtra = tip == 0 ? 0 : Math.clamp(TIP_GOAL - tip, 0, extra - note);
            content += extra - note - tipExtra;
            tip += tipExtra;

            int listHeight = beside || map == 0 ? content : content - GAP - map;
            Rect listArea = new Rect(left + inner - listWidth, card.y() + top, listWidth, listHeight);
            Rect mapArea = map == 0 ? new Rect(left, listArea.y(), 0, 0)
                    : beside ? new Rect(left, listArea.y(), mapWidth, content) : new Rect(left, listArea.bottom() + GAP, inner, map);
            Rect divider = new Rect(left, listArea.y() + content + PAD, inner, 1);
            Rect tipArea = new Rect(left, divider.bottom() + (tip == 0 ? 0 : PAD), inner, tip);
            Rect overlay = new Rect(left, tipArea.bottom() + PAD, inner, Ui.Button.NORMAL.height);
            Rect noteArea = new Rect(left, overlay.bottom() + (note == 0 ? 0 : PAD), inner, note == 0 ? 0 : GLYPH);
            return new Body(pad, new Rect(left + inner - SCAN_WIDTH, card.y() + top - 9 - Ui.Button.NORMAL.height, SCAN_WIDTH, Ui.Button.NORMAL.height), mapArea,
                    rows(listArea, causes), causes == 0 ? listArea : new Rect(left, listArea.y(), 0, 0), divider, tipArea, overlay, noteArea,
                    noteArea.bottom() + bottom - card.y());
        }

        private static List<Rect> rows(Rect area, int count) {
            int pitch = count < 2 ? 0 : Math.clamp((area.height() - ROW) / (count - 1), MIN_PITCH, MAX_PITCH);
            int top = area.y() + (area.height() - ROW - Math.max(0, count - 1) * pitch) / 2;
            return IntStream.range(0, count).mapToObj(i -> new Rect(area.x(), top + i * pitch, area.width(), ROW)).toList();
        }

        /** Whole quarters, because every tile is moved by a quarter of its width. */
        static int cell(int width, int ground) {
            return Math.min(MAX_CELL, width / ground) & ~3;
        }

        static int lift(int cell) {
            return cell * 11 / 10;
        }

        private static int mapHeight(int width, int ground, int captions) {
            int cell = cell(width, ground);
            return lift(cell) + ground * cell / 2 + 6 + captions * LINE - 2;
        }
    }

    record Bar(Rect area, int color) {
    }

    /** The colors follow the words of the server, and only an older one without them is judged by its tick time. */
    record Live(OptionalDouble mspt, String verdict, int color, List<String> load, String speed, int speedColor, List<String> facts) {
        static Live of(JsonObject lagWatch) {
            OptionalDouble mspt = HubData.number(lagWatch, "mspt");
            OptionalDouble tps = HubData.number(lagWatch, "tps");
            String sent = HubData.string(lagWatch, "verdict");
            int color = switch (sent) {
                case "Smooth" -> UiPalette.GREEN;
                case "Lagging" -> UiPalette.ORANGE;
                case "Heavy Lag" -> UiPalette.RED;
                case "" -> mspt.isEmpty() ? UiPalette.MUTED : mspt.getAsDouble() > BUDGET ? UiPalette.ORANGE : UiPalette.GREEN;
                default -> UiPalette.TEXT;
            };
            String verdict = LagWatchView.verdict(sent, mspt);
            String load = mspt.isEmpty() ? "" : String.format(Locale.ROOT, "%.1f of 50 ms", mspt.getAsDouble());
            String speed = tps.isEmpty() ? "" : String.format(Locale.ROOT, "%.1f", tps.getAsDouble());
            return new Live(mspt, verdict, color, load.isEmpty() ? List.of() : List.of(load + " per tick", load), speed, HubContent.tpsColor(tps.orElse(0)),
                    lines(verdict, load.isEmpty() ? "" : load + " per tick", speed.isEmpty() ? "" : speed + " ticks per second (20 is full speed)"));
        }

        boolean measured() {
            return mspt.isPresent();
        }
    }

    /** Null as averaged is a server that does not say which of the two it sends. */
    record History(@Nullable List<Double> samples, @Nullable Boolean averaged, boolean measured, @Nullable URI viewer) {
        static History of(JsonObject lagWatch) {
            return new History(LagWatchView.samples(lagWatch), switch (HubData.string(lagWatch, "samplesAveraged")) {
                case "true" -> Boolean.TRUE;
                case "false" -> Boolean.FALSE;
                default -> null;
            }, HubData.number(lagWatch, "mspt").isPresent(), HubData.webUri(HubData.string(lagWatch, "url")));
        }

        boolean isEmpty() {
            return samples == null || samples.isEmpty();
        }

        String title(int shown) {
            return averaged == null ? "Recent tick times" : averaged ? "Recent averages" : "Last " + shown + (shown == 1 ? " tick" : " ticks");
        }

        List<String> peaks(double peak) {
            String highest = String.format(Locale.ROOT, peak < 100 ? "%.1f ms" : "%.0f ms", peak);
            return Boolean.TRUE.equals(averaged) ? List.of("Highest average " + highest, "Highest " + highest) : List.of("Highest " + highest);
        }
    }

    /** The history at its place; limit is the height of 50 ms, and without bars there is only the text of what is missing. */
    record Graph(Rect area, Rect plot, String title, List<Bar> bars, int limit, String highest, String missing, List<String> summary, @Nullable URI viewer,
                 List<String> tip) {
        static Graph of(Font font, History history, List<String> summary, Rect area) {
            Rect plot = new Rect(area.x(), area.y() + PLOT_Y, area.width(), area.height() - HISTORY - summaryHeight(summary.size()));
            String scan = String.join(" ", summary);
            if (history.isEmpty()) {
                String missing = history.samples() == null && history.measured() ? "No tick history" : "No ticks measured yet";
                return new Graph(area, plot, GRAPH, List.of(), plot.y(), "", missing, summary, history.viewer(), lines(missing, scan));
            }
            List<Double> shown = history.samples().subList(Math.max(0, history.samples().size() - plot.width()), history.samples().size());
            double peak = shown.stream().mapToDouble(Double::doubleValue).max().orElseThrow();
            double scale = peak <= CALM_SCALE ? CALM_SCALE : SPIKE_SCALE;
            List<String> peaks = history.peaks(peak);
            return new Graph(area, plot, history.title(shown.size()), LagWatchView.bars(shown, plot, scale), plot.bottom() - barHeight(BUDGET, scale, plot.height()),
                    Ui.fitting(font, peaks, area.width()), "", summary, history.viewer(),
                    lines(history.title(shown.size()), peaks.getFirst(), "Above 50 ms per tick the game slows down",
                            Boolean.TRUE.equals(history.averaged()) ? "Every bar is an average, not a single tick" : "", scan));
        }
    }

    /** Without a complete position from the server, dimension is null and the cause cannot be shown in the world. */
    record Cause(String name, String value, double ms, long count, @Nullable ResourceLocation dimension, int x, int y, int z, String why, String fix) {
        static Cause of(JsonObject finding) {
            String name = HubData.string(finding, "name");
            String value = HubData.string(finding, "value");
            OptionalLong sent = HubExtras.whole(finding, "count");
            Matcher together = TOGETHER.matcher(name);
            boolean counted = together.matches();
            long count = sent.isPresent() ? sent.getAsLong() : counted ? Long.parseLong("0" + together.group(2).replace(",", "")) : 0;
            Matcher cost = COST.matcher(value);
            OptionalDouble x = HubData.number(finding, "x");
            OptionalDouble y = HubData.number(finding, "y");
            OptionalDouble z = HubData.number(finding, "z");
            String dimension = HubData.string(finding, "dimension");
            boolean placed = x.isPresent() && y.isPresent() && z.isPresent() && !dimension.isEmpty();
            return new Cause(counted ? together.group(1) : name, value, cost.matches() ? Double.parseDouble(cost.group(1)) : -1, count,
                    placed ? ResourceLocation.tryParse(dimension) : null, placed ? (int) x.getAsDouble() : 0, placed ? (int) y.getAsDouble() : 0,
                    placed ? (int) z.getAsDouble() : 0, HubData.string(finding, "why"), HubData.string(finding, "fix"));
        }

        boolean measured() {
            return ms >= 0;
        }

        String cost() {
            return measured() ? value.substring(0, value.indexOf("/t")) : value;
        }

        String many() {
            return count > 1 ? String.format(Locale.ROOT, "%,d of them", count) : "";
        }

        String place() {
            return dimension == null ? "" : LimitsView.dimensionName(dimension.toString());
        }

        String coordinates() {
            return x + ", " + y + ", " + z;
        }

        boolean canHighlight(@Nullable ResourceLocation current) {
            return dimension != null && (current == null || dimension.equals(current));
        }

        String argument() {
            return dimension + " " + coordinates().replace(",", "");
        }

        /** From long to short; coordinates are never cut. */
        List<String> positions(@Nullable ResourceLocation current) {
            if (dimension == null) {
                return List.of(joined(many(), "Position unknown"), "Position unknown");
            }
            if (canHighlight(current)) {
                return List.of(joined(many(), coordinates()), coordinates(), place());
            }
            return List.of(joined(many(), place(), coordinates()), joined(place(), coordinates()), place(), coordinates());
        }

        List<String> tip(@Nullable ResourceLocation current) {
            String action = dimension == null ? "" : canHighlight(current) ? "Closes this page and marks the spot" : "Go to " + place() + " to see it";
            return lines(name, value.replace("ms/t", "ms per tick"), many(), dimension == null ? "Position unknown" : joined(coordinates(), place()), why, fix, action);
        }

        private static String joined(String... parts) {
            return Stream.of(parts).filter(part -> !part.isEmpty()).collect(Collectors.joining(" · "));
        }
    }

    /** The x and z are chunk coordinates. */
    record Column(int x, int z, double ms) {
        String name() {
            return "Chunk " + x + ", " + z;
        }

        String cost() {
            return ms < 0.005 ? "less than 0.01 ms per tick" : String.format(Locale.ROOT, "%.2f ms per tick", ms);
        }
    }

    /** A square piece of one dimension with its columns from back to front; total also counts the chunks outside it. */
    record Ground(String dimension, int west, int north, int side, List<Column> columns, long total, boolean hotspots) {
        /** The costs of the own chunks, or without them the hottest spot of each cause; null when neither makes a map. */
        @Nullable
        static Ground of(JsonObject lagWatch, @Nullable List<Cause> causes, @Nullable ResourceLocation current) {
            Optional<List<HubExtras.ChunkCost>> sent = HubExtras.chunks(lagWatch);
            if (sent.isEmpty()) {
                return causes == null ? null : hotspots(causes, current);
            }
            List<HubExtras.ChunkCost> chunks = sent.get();
            if (chunks.isEmpty()) {
                return null;
            }
            HubExtras.ChunkCost top = chunks.stream().max(Comparator.comparingDouble(HubExtras.ChunkCost::ms)).orElseThrow();
            List<Column> near = chunks.stream().filter(chunk -> chunk.dimension().equals(top.dimension()))
                    .map(chunk -> new Column(chunk.x(), chunk.z(), chunk.ms())).toList();
            long total = Math.max(chunks.size(), HubExtras.whole(lagWatch, "chunkCount").orElse(0));
            return around(top.dimension(), heaviest(near, top.x(), top.z()), total, false);
        }

        // One cost covers all sources of a cause and causes overlap, so a chunk never gets the sum of two.
        @Nullable
        private static Ground hotspots(List<Cause> causes, @Nullable ResourceLocation current) {
            List<Cause> known = causes.stream().filter(cause -> cause.dimension() != null && cause.measured()).toList();
            if (known.isEmpty()) {
                return null;
            }
            ResourceLocation dimension = current == null ? known.getFirst().dimension() : current;
            Map<ChunkPos, Column> highest = new HashMap<>();
            for (Cause cause : known) {
                if (!dimension.equals(cause.dimension())) {
                    return null;
                }
                ChunkPos chunk = new ChunkPos(cause.x() >> 4, cause.z() >> 4);
                highest.merge(chunk, new Column(chunk.x, chunk.z, cause.ms()), (one, other) -> one.ms() >= other.ms() ? one : other);
            }
            List<Column> columns = List.copyOf(highest.values());
            boolean near = span(columns.stream().mapToInt(Column::x)) <= LARGE_GROUND && span(columns.stream().mapToInt(Column::z)) <= LARGE_GROUND;
            return near ? around(dimension.toString(), columns, columns.size(), true) : null;
        }

        /** The largest square around the heaviest chunk that holds the most cost. */
        private static List<Column> heaviest(List<Column> columns, int x, int z) {
            List<Column> best = List.of();
            double most = -1;
            for (int west = x - LARGE_GROUND + 1; west <= x; west++) {
                for (int north = z - LARGE_GROUND + 1; north <= z; north++) {
                    int left = west;
                    int top = north;
                    List<Column> inside = columns.stream().filter(column -> column.x() >= left && column.x() < left + LARGE_GROUND
                            && column.z() >= top && column.z() < top + LARGE_GROUND).toList();
                    double cost = inside.stream().mapToDouble(Column::ms).sum();
                    if (cost > most || cost == most && inside.size() > best.size()) {
                        most = cost;
                        best = inside;
                    }
                }
            }
            return best;
        }

        private static Ground around(String dimension, List<Column> columns, long total, boolean hotspots) {
            int width = span(columns.stream().mapToInt(Column::x));
            int depth = span(columns.stream().mapToInt(Column::z));
            int side = Math.max(width, depth) <= SMALL_GROUND ? SMALL_GROUND : LARGE_GROUND;
            int west = columns.stream().mapToInt(Column::x).min().orElseThrow() - (side - width) / 2;
            int north = columns.stream().mapToInt(Column::z).min().orElseThrow() - (side - depth) / 2;
            List<Column> ordered = columns.stream().sorted(Comparator.comparingInt((Column column) -> column.x() + column.z()).thenComparingInt(Column::x)).toList();
            return new Ground(dimension, west, north, side, ordered, total, hotspots);
        }

        private static int span(IntStream values) {
            var range = values.summaryStatistics();
            return range.getMax() - range.getMin() + 1;
        }

        double highest() {
            return columns.stream().mapToDouble(Column::ms).max().orElse(0);
        }

        /** What is not on the map, or not where the player is. */
        String outside(@Nullable ResourceLocation current) {
            boolean here = dimension.equals((current == null ? Level.OVERWORLD.location() : current).toString());
            return Stream.of(columns.size() < total ? String.format(Locale.ROOT, "%,d of %,d chunks", columns.size(), total) : "",
                    here ? "" : "in " + LimitsView.dimensionName(dimension)).filter(part -> !part.isEmpty()).collect(Collectors.joining(" "));
        }

        List<String> tip(@Nullable ResourceLocation current) {
            Stream<String> heaviest = columns.stream().sorted(Comparator.comparingDouble(Column::ms).reversed()).limit(3)
                    .map(column -> column.name() + ": " + column.cost());
            return Stream.concat(heaviest, lines(hotspots ? "Only the hottest spot of each cause" : "Only your own claims",
                    "Colors compare them with your heaviest", outside(current)).stream()).toList();
        }
    }

    /** One cause with all that its row shows. */
    private record Entry(Cause cause, ItemStack picture, double share, boolean shows, List<String> positions, List<String> tip) {
        static List<Entry> of(JsonObject lagWatch, List<Cause> causes, @Nullable ResourceLocation current) {
            List<JsonObject> findings = HubData.objects(lagWatch, "findings");
            double highest = causes.stream().mapToDouble(Cause::ms).max().orElse(0);
            return IntStream.range(0, causes.size()).mapToObj(i -> {
                Cause cause = causes.get(i);
                ItemStack named = HubExtras.subject(findings.get(i)).map(Pictures::subject).orElse(ItemStack.EMPTY);
                return new Entry(cause, named.isEmpty() ? loaded(cause) : named, highest > 0 ? Math.max(0, cause.ms()) / highest : 0,
                        cause.canHighlight(current), cause.positions(current), cause.tip(current));
            }).toList();
        }
    }

    /** Null as causes is no result, unlike a scan that found nothing; null as overlay is a server that cannot tell. */
    private record Scan(boolean scanned, @Nullable List<Entry> causes, @Nullable Ground ground, OptionalLong age, @Nullable Boolean overlay) {
        static Scan of(JsonObject lagWatch, @Nullable ResourceLocation current) {
            List<Cause> causes = LagWatchView.causes(lagWatch);
            OptionalLong age = HubExtras.whole(lagWatch, "findingsAge");
            // A newer server also dates a world scan of an admin, which says nothing about the own base.
            boolean older = !HubData.string(lagWatch, "summary").isEmpty() && HubExtras.whole(lagWatch, "summaryAge").isEmpty();
            return new Scan(causes != null || age.isPresent() || HubExtras.chunks(lagWatch).isPresent() || older,
                    causes == null ? null : Entry.of(lagWatch, causes, current), Ground.of(lagWatch, causes, current), age,
                    switch (HubData.string(lagWatch, "overlay")) {
                        case "true" -> Boolean.TRUE;
                        case "false" -> Boolean.FALSE;
                        default -> null;
                    });
        }

        /** The scan found no costly spots, so nothing on the map is one. */
        boolean calm() {
            return causes != null && causes.isEmpty();
        }

        /** Causes come with the highest cost first. */
        @Nullable
        Entry advised() {
            return causes == null ? null : causes.stream().filter(entry -> !entry.cause().fix().isEmpty()).findFirst().orElse(null);
        }

        List<String> ages() {
            if (!scanned) {
                return List.of("Not scanned yet");
            }
            return age.isEmpty() ? List.of("From your last scan", "Last scan")
                    : Stream.concat(Stream.of("Scanned " + ago(age.getAsLong()).getFirst()), ago(age.getAsLong()).stream()).toList();
        }
    }

    /** The fix for the first cause that has one; no lines when the server sends none. */
    private record Tip(@Nullable Entry entry, boolean pictured, List<String> lines) {
        static Tip of(Font font, @Nullable Entry entry, int inner) {
            if (entry == null) {
                return new Tip(null, false, List.of());
            }
            int room = inner - 2 * PAD;
            boolean pictured = !entry.picture().isEmpty() && room >= TIP_WITH_PICTURE;
            return new Tip(entry, pictured, Ui.wrap(font, entry.cause().fix(), room - (pictured ? TIP_PICTURE + PAD : 0), Integer.MAX_VALUE));
        }
    }

    /** All that stays the same until the next snapshot; without a meter the page is narrow. */
    private record Page(JsonObject lagWatch, int width, int height, Font font, @Nullable ResourceLocation current, Live live, @Nullable Meter meter,
                        Graph graph, Scan scan, String outside, List<String> chunkTip, Tip tip, Body body, Layout layout) {
        static Page of(JsonObject lagWatch, int width, int height, Font font, @Nullable ResourceLocation current) {
            boolean stacked = Layout.stacked(width);
            int serverWidth = Layout.serverWidth(width);
            List<String> summary = summary(lagWatch, font, serverWidth - 2 * (stacked ? PAD : Meter.pad(serverWidth, height)));
            Scan scan = Scan.of(lagWatch, current);
            Ground ground = scan.ground();
            String outside = ground == null ? "" : ground.outside(current);
            Rect base = Layout.baseTop(width);
            Tip tip = Tip.of(font, scan.advised(), base.width() - 2 * Body.pad(base.width()));
            Body body = Body.of(base, stacked ? 0 : height, ground == null ? 0 : ground.side(), outside.isEmpty() ? 1 : 2,
                    scan.causes() == null ? 0 : scan.causes().size(), tip.lines().size());
            Layout layout = Layout.of(width, height, summary.size(), body.height());
            return new Page(lagWatch, width, height, font, current, Live.of(lagWatch), stacked ? null : Meter.of(serverWidth, height, summary.size()),
                    Graph.of(font, History.of(lagWatch), summary, layout.graph()), scan, outside, ground == null ? List.of() : ground.tip(current), tip, body, layout);
        }

        // The tick times of a scan are those of the whole server, so they never stand beside the costs of the base.
        private static List<String> summary(JsonObject lagWatch, Font font, int room) {
            String text = HubData.string(lagWatch, "summary");
            OptionalLong age = HubExtras.whole(lagWatch, "summaryAge");
            return text.isEmpty() ? List.of() : Ui.wrap(font, age.isEmpty() ? text : text + " · " + ago(age.getAsLong()).getFirst(), room, Integer.MAX_VALUE);
        }

        boolean shows(JsonObject other, int width, int height, Font font, @Nullable ResourceLocation current) {
            return lagWatch == other && this.width == width && this.height == height && this.font == font
                    && (current == null ? this.current == null : current.equals(this.current));
        }
    }

    /** Draws in content coordinates and returns the content height. */
    int draw(BetterUiScreen s, JsonObject root, int width, int height) {
        JsonObject lagWatch = HubData.section(root, "lagwatch");
        if (lagWatch == null) {
            page = null;
            return unavailable(s, width);
        }
        Level level = Minecraft.getInstance().level;
        ResourceLocation current = level == null ? null : level.dimension().location();
        if (page == null || !page.shows(lagWatch, width, height, s.font(), current)) {
            page = Page.of(lagWatch, width, height, s.font(), current);
        }
        Layout layout = page.layout();
        if (page.meter() == null) {
            try (Motion.Scope in = Motion.enter(s.graphics(), layout.server(), 0)) {
                strip(s, page.live(), layout.server());
            }
            try (Motion.Scope in = Motion.enter(s.graphics(), layout.base(), 1)) {
                base(s, page);
            }
            Rect card = layout.history();
            try (Motion.Scope in = Motion.enter(s.graphics(), card, 2)) {
                Ui.card(s.graphics(), card, Ui.State.PLAIN, false);
                ShopArt.text(s.graphics(), s.font(), SERVER, card.x() + PAD, card.y() + PAD, 1, UiPalette.TEXT);
                history(s, page.graph());
            }
        } else {
            try (Motion.Scope in = Motion.enter(s.graphics(), layout.server(), 0)) {
                server(s, page.live(), page.meter(), layout.server());
                history(s, page.graph());
            }
            try (Motion.Scope in = Motion.enter(s.graphics(), layout.base(), 1)) {
                base(s, page);
            }
        }
        return layout.height();
    }

    private static int unavailable(BetterUiScreen s, int width) {
        Rect card = new Rect(0, 0, width, 2 * PAD + LINE + GLYPH + 1);
        try (Motion.Scope in = Motion.enter(s.graphics(), card, 0)) {
            Ui.card(s.graphics(), card, Ui.State.PLAIN, false);
            ShopArt.text(s.graphics(), s.font(), "LagWatch", PAD, PAD, 1, UiPalette.TEXT);
            ShopArt.text(s.graphics(), s.font(), "Not available on this server", PAD, PAD + LINE + 1, 1, UiPalette.MUTED);
        }
        s.hit(card, "LagWatch: Not available on this server", List.of(), null);
        return card.height();
    }

    // The server uses the short words of the Better-LagWatch dashboard, and an older one sends no verdict at all.
    static String verdict(String sent, OptionalDouble mspt) {
        return switch (sent) {
            case "Smooth" -> "Runs smoothly";
            case "Lagging" -> "Runs slowly";
            case "Heavy Lag" -> "Lags heavily";
            case "" -> mspt.isEmpty() ? "Not measured yet" : mspt.getAsDouble() > BUDGET ? "Runs slowly" : "Runs smoothly";
            default -> sent;
        };
    }

    private static void server(BetterUiScreen s, Live live, Meter meter, Rect card) {
        GuiGraphics g = s.graphics();
        Font font = s.font();
        Ui.card(g, card, Ui.State.PLAIN, false);
        int pad = meter.big() ? WIDE_PAD : PAD;
        int inner = card.width() - 2 * pad;
        ShopArt.text(g, font, SERVER, pad, meter.big() ? 10 : PAD, 1, UiPalette.TEXT);
        gauge(g, live, meter.cx(), meter.cy(), meter.radius());
        int ends = meter.cy() + (meter.big() ? 6 : 4);
        ShopArt.text(g, font, "fast", meter.cx() - meter.radius(), ends, 1, live.measured() ? UiPalette.GREEN : UiPalette.DISABLED);
        ShopArt.text(g, font, "slow", meter.cx() + meter.radius() - font.width("slow"), ends, 1, live.measured() ? UiPalette.RED : UiPalette.DISABLED);

        float size = Math.max(1, (meter.big() ? Ui.Type.TITLE : Ui.Type.HEADING).in(font, live.verdict(), inner));
        int verdict = meter.cy() + (meter.big() ? 26 : 18);
        centered(g, font, Ui.fit(font, live.verdict(), inner), meter.cx(), verdict, size, live.color());
        int load = meter.cy() + (meter.big() ? 48 : 35);
        centered(g, font, Ui.fitting(font, live.load(), inner), meter.cx(), load, 1, UiPalette.MUTED);
        if (!live.speed().isEmpty() && meter.big()) {
            centered(g, font, live.speed(), meter.cx(), meter.cy() + 70, 3, live.speedColor());
            String unit = Ui.fitting(font, List.of("ticks per second (20 is full speed)", "ticks per second"), inner);
            centered(g, font, unit, meter.cx(), meter.cy() + 97, 1, UiPalette.MUTED);
        } else if (!live.speed().isEmpty()) {
            centered(g, font, live.speed() + " ticks per second", meter.cx(), load + 11, 1, live.speedColor());
        }
        s.hit(new Rect(card.x(), card.y(), card.width(), meter.graph().y() - 4), SERVER, live.facts(), null);
    }

    /** The server card of a narrow page, with the texts beside the meter. */
    private static void strip(BetterUiScreen s, Live live, Rect card) {
        GuiGraphics g = s.graphics();
        Font font = s.font();
        Ui.card(g, card, Ui.State.PLAIN, false);
        ShopArt.text(g, font, SERVER, card.x() + PAD, card.y() + PAD, 1, UiPalette.TEXT);
        gauge(g, live, card.x() + PAD + STRIP_RADIUS, card.y() + STRIP_TOP + STRIP_RADIUS, STRIP_RADIUS);
        int x = card.x() + PAD + 2 * STRIP_RADIUS + COLUMN_GAP;
        int room = card.right() - PAD - x;
        float size = Math.max(1, Ui.Type.TITLE.in(font, live.verdict(), room));
        int y = card.y() + STRIP_TOP + 2;
        ShopArt.text(g, font, Ui.fit(font, live.verdict(), room), x, y, size, live.color());
        y += Math.round(GLYPH * size) + 5;
        ShopArt.text(g, font, Ui.fitting(font, live.load(), room), x, y, 1, UiPalette.MUTED);
        if (!live.speed().isEmpty()) {
            String speed = Ui.fitting(font, List.of(live.speed() + " ticks per second", live.speed() + " TPS"), room);
            ShopArt.text(g, font, speed, x, y + LINE + 1, 1, live.speedColor());
        }
        s.hit(card, SERVER, live.facts(), null);
    }

    /** The colors change where the words of the server change: above 50 ms, and below 15 ticks per second. */
    private static void gauge(GuiGraphics g, Live live, int cx, int cy, int radius) {
        boolean measured = live.measured();
        int width = Math.max(5, radius / 7);
        float slow = (float) (BUDGET / METER_END * 180 - 90);
        float heavy = (float) (HEAVY / METER_END * 180 - 90);
        ShopArt.arc(g, cx, cy, radius, width, -90, slow - ARC_GAP, measured ? UiPalette.GREEN : UiPalette.BORDER);
        ShopArt.arc(g, cx, cy, radius, width, slow + ARC_GAP, heavy - ARC_GAP, measured ? UiPalette.ORANGE : UiPalette.BORDER);
        ShopArt.arc(g, cx, cy, radius, width, heavy + ARC_GAP, 90, measured ? UiPalette.RED : UiPalette.BORDER);
        if (measured) {
            ShopArt.needle(g, cx, cy, radius * 3 / 4, Motion.fill("lagwatch needle", live.mspt().getAsDouble() / METER_END));
        }
    }

    private static void history(BetterUiScreen s, Graph graph) {
        GuiGraphics g = s.graphics();
        Font font = s.font();
        Rect area = graph.area();
        Rect plot = graph.plot();
        ShopArt.text(g, font, graph.title(), area.x(), area.y(), 1, UiPalette.MUTED);
        ShopArt.text(g, font, graph.missing(), area.x(), plot.y() + (plot.height() - GLYPH) / 2, 1, UiPalette.MUTED);
        plot(g, graph);
        int foot = plot.bottom() + 6;
        if (!graph.bars().isEmpty()) {
            ShopArt.text(g, font, graph.highest(), area.x(), foot, 1, UiPalette.MUTED);
            String limit = Ui.fitting(font, List.of("Limit 50 ms", "50 ms"), area.width() - font.width(graph.highest()) - PAD);
            ShopArt.text(g, font, limit, area.right() - font.width(limit), foot, 1, UiPalette.RED);
        }
        if (!graph.summary().isEmpty()) {
            int top = foot + GLYPH;
            g.fill(area.x(), top + SUMMARY_GAP / 2, area.right(), top + SUMMARY_GAP / 2 + 1, UiPalette.BORDER);
            for (int i = 0; i < graph.summary().size(); i++) {
                ShopArt.text(g, font, graph.summary().get(i), area.x(), top + SUMMARY_GAP + i * LINE, 1, UiPalette.MUTED);
            }
        }
        s.hit(area, GRAPH, graph.tip(), null);
        URI viewer = graph.viewer();
        if (viewer != null) {
            Rect link = new Rect(area.right() - Icon.LINK.width() - 4, area.y() - 4, Icon.LINK.width() + 8, GLYPH + 8);
            ShopArt.icon(g, Icon.LINK, link.x() + 4, area.y() + 1, 1, Motion.mix(UiPalette.CYAN, UiPalette.TEXT, Motion.hover(link, s.pointed(link))));
            s.hit(link, VIEWER, List.of("Opens the LagWatch website"), () -> ConfirmLinkScreen.confirmLinkNow(s, viewer, false));
        }
    }

    // On its own every bar would be a draw call.
    @SuppressWarnings("deprecation")
    private static void plot(GuiGraphics g, Graph graph) {
        Rect plot = graph.plot();
        g.drawManaged(() -> {
            for (Bar bar : graph.bars()) {
                g.fill(bar.area().x(), bar.area().y(), bar.area().right(), bar.area().bottom(), bar.color());
            }
            g.fill(plot.x(), plot.bottom(), plot.right(), plot.bottom() + 1, UiPalette.BORDER);
            if (!graph.bars().isEmpty()) {
                g.fill(plot.x(), graph.limit(), plot.right(), graph.limit() + 1, LIMIT_LINE);
            }
        });
    }

    /** The newest sample touches the right edge; dense histories join up into one silhouette. */
    static List<Bar> bars(List<Double> samples, Rect plot, double scale) {
        int slots = Math.max(samples.size(), Math.ceilDiv(plot.width(), MAX_SLOT));
        int slotWidth = plot.width() / slots;
        int space = slotWidth >= 8 ? 2 : slotWidth >= 5 ? 1 : 0;
        int first = slots - samples.size();
        List<Bar> bars = new ArrayList<>(samples.size());
        for (int i = 0; i < samples.size(); i++) {
            int left = plot.x() + plot.width() * (first + i) / slots;
            int right = plot.x() + plot.width() * (first + i + 1) / slots;
            int height = barHeight(samples.get(i), scale, plot.height());
            bars.add(new Bar(new Rect(left + space, plot.bottom() - height, right - left - space, height), tickColor(samples.get(i))));
        }
        return bars;
    }

    private static int tickColor(double mspt) {
        return mspt > BUDGET ? UiPalette.RED : mspt >= NEAR_BUDGET ? UiPalette.ORANGE : UiPalette.GREEN;
    }

    private static int barHeight(double mspt, double scale, int plotHeight) {
        return Math.clamp(Math.round(mspt / scale * plotHeight), 1, plotHeight);
    }

    /** Oldest first, or null when the server sends no history. */
    @Nullable
    static List<Double> samples(JsonObject lagWatch) {
        if (!(lagWatch.get("samples") instanceof JsonArray array)) {
            return null;
        }
        List<Double> samples = new ArrayList<>(array.size());
        for (JsonElement element : array) {
            if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber()) {
                double mspt = element.getAsDouble();
                if (Double.isFinite(mspt) && mspt >= 0) {
                    samples.add(mspt);
                }
            }
        }
        return samples;
    }

    /** Null when the player has not scanned yet, unlike a scan that found nothing. */
    @Nullable
    static List<Cause> causes(JsonObject lagWatch) {
        return lagWatch.get("findings") instanceof JsonArray
                ? HubData.objects(lagWatch, "findings").stream().limit(MAX_CAUSES).map(Cause::of).toList() : null;
    }

    /** The block at that spot, if this client has it loaded and it is what the cause is called. */
    private static ItemStack loaded(Cause cause) {
        Level level = Minecraft.getInstance().level;
        LevelChunk chunk = level == null || !level.dimension().location().equals(cause.dimension()) ? null
                : level.getChunkSource().getChunkNow(cause.x() >> 4, cause.z() >> 4);
        if (chunk == null) {
            return ItemStack.EMPTY;
        }
        BlockPos spot = new BlockPos(cause.x(), cause.y(), cause.z());
        Block block = chunk.getBlockState(spot).getBlock();
        BlockEntity entity = chunk.getBlockEntities().get(spot);
        boolean same = isNamed(BuiltInRegistries.BLOCK.getKey(block), cause.name())
                || entity != null && isNamed(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(entity.getType()), cause.name());
        return same ? new ItemStack(block) : ItemStack.EMPTY;
    }

    /** Better-LagWatch calls minecraft:oak_chest "Oak chest". */
    static boolean isNamed(@Nullable ResourceLocation id, String name) {
        return id != null && StringUtils.capitalize(id.getPath().replaceAll("[_/.]+", " ").strip()).equals(name);
    }

    private static void base(BetterUiScreen s, Page page) {
        GuiGraphics g = s.graphics();
        Font font = s.font();
        Rect card = page.layout().base();
        Body body = page.body();
        Scan scan = page.scan();
        Ui.card(g, card, Ui.State.PLAIN, false);
        int x = card.x() + body.pad();
        int room = body.scan().x() - GAP - x;
        ShopArt.text(g, font, Ui.fitting(font, List.of("What costs the most in your base?", "What costs the most?", "Your base"), room),
                x, body.scan().y() + 1, 1, UiPalette.TEXT);
        ShopArt.text(g, font, Ui.fitting(font, scan.ages(), room), x, body.scan().y() + 12, 1, UiPalette.MUTED);
        scanButton(s, scan.scanned(), body.scan());

        if (scan.ground() != null) {
            map(s, scan.ground(), scan.calm(), page.outside(), page.chunkTip(), body.map());
        }
        for (int i = 0; i < body.rows().size(); i++) {
            Rect row = body.rows().get(i);
            Entry entry = scan.causes().get(i);
            try (Motion.Scope in = Motion.card(g, row, Math.min(i, 3), entry.shows() && s.pointed(row))) {
                cause(s, entry, i + 1, row);
            }
        }
        if (body.state().height() > 0) {
            state(s, scan, body.state());
        }
        g.fill(body.divider().x(), body.divider().y(), body.divider().right(), body.divider().bottom(), UiPalette.BORDER);
        if (body.tip().height() > 0) {
            tip(s, page.tip(), body.tip());
        }
        overlay(s, scan.overlay(), body.overlay());
        if (body.note().height() > 0) {
            ShopArt.text(g, font, Ui.fitting(font, List.of("This is only your own claims, not the whole server.", "Only your own claims"), body.note().width()),
                    body.note().x(), body.note().y(), 1, UiPalette.MUTED);
        }
    }

    private static void scanButton(BetterUiScreen s, boolean again, Rect area) {
        Ui.itemButton(s.graphics(), s.font(), area, Pictures.item(SPYGLASS), List.of(again ? "Scan again" : "Scan my base", "Scan"), Look.PRIMARY,
                s.pointed(area));
        s.hit(area, SCAN, List.of("Measures what your own claims cost"), () -> s.action("lagwatch_scan", ""));
    }

    private static void map(BetterUiScreen s, Ground ground, boolean calm, String outside, List<String> tip, Rect area) {
        GuiGraphics g = s.graphics();
        Font font = s.font();
        double highest = ground.highest();
        int cell = Body.cell(area.width(), ground.side());
        int lift = Body.lift(cell);
        int captions = outside.isEmpty() ? 1 : 2;
        int depth = ground.side() * cell / 2;
        int cx = area.x() + area.width() / 2;
        int back = area.y() + (area.height() - Body.mapHeight(area.width(), ground.side(), captions)) / 2 + lift;
        ShopArt.prism(g, cx, back + depth, ground.side() * cell, 0, GROUND);
        Column pointed = null;
        for (Column column : ground.columns()) {
            int east = column.x() - ground.west();
            int south = column.z() - ground.north();
            double share = highest > 0 ? column.ms() / highest : 0;
            int height = Math.max(LEAST_COLUMN, (int) Math.round(lift * share));
            int middle = cx + (east - south) * cell / 2;
            int front = back + (east + south + 2) * cell / 4;
            ShopArt.prism(g, middle, front, cell, height, calm ? UiPalette.GREEN : heat(share));
            if (s.pointed(new Rect(middle - cell / 4, front - height - cell * 3 / 8, cell / 2, height + cell / 4))) {
                pointed = column;
            }
        }
        List<String> captionTexts = ground.hotspots() ? List.of("Hottest spot of each cause", "Hottest spots")
                : List.of("Your chunks: higher = heavier", "Higher = heavier");
        int y = back + depth + 6;
        centered(g, font, Ui.fitting(font, captionTexts, area.width()), cx, y, 1, UiPalette.MUTED);
        centered(g, font, Ui.fit(font, outside, area.width()), cx, y + LINE, 1, UiPalette.MUTED);
        s.hit(area, CHUNKS, pointed == null ? tip : List.of(pointed.name(), pointed.cost()), null);
    }

    /** Compares with the heaviest one, because even that can be light for the server. */
    static int heat(double share) {
        return share >= 0.75 ? UiPalette.RED : share >= 0.4 ? UiPalette.ORANGE : share >= 0.2 ? UiPalette.GOLD : UiPalette.GREEN;
    }

    private static void cause(BetterUiScreen s, Entry entry, int rank, Rect row) {
        GuiGraphics g = s.graphics();
        Font font = s.font();
        Cause cause = entry.cause();
        boolean hovered = entry.shows() && s.pointed(row);
        Rect tile = new Rect(row.x(), row.y(), ROW, ROW);
        ShopArt.panel(g, tile, UiPalette.BACKDROP, hovered ? UiPalette.CYAN : 0);
        if (entry.picture().isEmpty()) {
            centered(g, font, Integer.toString(rank), tile.x() + ROW / 2, tile.y() + (ROW - 2 * GLYPH) / 2 + 1, 2, UiPalette.MUTED);
        } else {
            try (Motion.Scope tilt = Motion.lively(g, tile.x() + ROW / 2F, tile.y() + ROW / 2F, Motion.hover(row, hovered))) {
                ShopArt.item(g, font, entry.picture(), tile.x() + 2, tile.y() + 2, 1.5F, 0, 0);
            }
        }

        int x = row.x() + ROW_TEXT;
        int width = row.width() - ROW_TEXT;
        int color = cause.measured() ? heat(entry.share()) : UiPalette.TEXT;
        String cost = Ui.fit(font, cause.cost(), cause.measured() ? width : width / 2);
        ShopArt.text(g, font, cost, row.right() - font.width(cost), row.y() + 1, 1, color);
        ShopArt.text(g, font, Ui.fit(font, cause.name(), width - font.width(cost) - 6), x, row.y() + 1, 1, hovered ? UiPalette.CYAN : UiPalette.TEXT);
        if (cause.measured()) {
            ShopArt.bar(g, new Rect(x, row.y() + 11, width, 4), entry.share(), color);
        }
        if (entry.shows()) {
            ShopArt.icon(g, Icon.EYE, row.right() - Icon.EYE.width(), row.y() + 19, 1, UiPalette.CYAN);
        }
        int room = width - (entry.shows() ? Icon.EYE.width() + 3 : 0);
        ShopArt.text(g, font, Ui.fitting(font, entry.positions(), room), x, row.y() + 19, 1, UiPalette.MUTED);
        s.hit(row, entry.shows() ? SHOW + cause.name() : cause.name(), entry.tip(), !entry.shows() ? null : () -> {
            s.action("lagwatch_highlight", cause.argument());
            s.onClose();
        });
    }

    private static void state(BetterUiScreen s, Scan scan, Rect area) {
        GuiGraphics g = s.graphics();
        String title = scan.calm() ? "No costly spots" : scan.scanned() ? "No causes for your base yet" : "No scan yet";
        String detail = scan.calm() ? "Your last scan looks good" : scan.scanned() ? "" : "See what costs the most";
        if (area.height() >= LARGE_STATE) {
            largeState(s, scan.calm(), title, detail, area);
            return;
        }
        int text = Math.max(s.font().width(title), s.font().width(detail));
        boolean pictured = area.width() >= 2 * ITEM + PAD + text;
        int left = area.x() + (area.width() - text - (pictured ? 2 * ITEM + PAD : 0)) / 2;
        int y = area.y() + (area.height() - 2 * ITEM) / 2;
        if (pictured && scan.calm()) {
            ShopArt.icon(g, Icon.CHECK, left + 4, y + 7, 3, UiPalette.GREEN);
        } else if (pictured) {
            ShopArt.item(g, s.font(), Pictures.item(SPYGLASS), left, y, 2, 0, 0);
        }
        int x = left + (pictured ? 2 * ITEM + PAD : 0);
        ShopArt.text(g, s.font(), title, x, y + (detail.isEmpty() ? 12 : 6), 1, scan.calm() ? UiPalette.GREEN : UiPalette.TEXT);
        ShopArt.text(g, s.font(), detail, x, y + 18, 1, UiPalette.MUTED);
        s.hit(area, title, detail.isEmpty() ? List.of() : List.of(detail), null);
    }

    /** The only thing in the card, so it takes the middle of its room. */
    private static void largeState(BetterUiScreen s, boolean calm, String title, String detail, Rect area) {
        GuiGraphics g = s.graphics();
        int middle = area.x() + area.width() / 2;
        int y = area.y() + (area.height() - STATE_PICTURE - Ui.WIDE - Ui.Type.TITLE.height() - Ui.SMALL - GLYPH) / 2;
        if (calm) {
            int scale = STATE_PICTURE / Icon.CHECK.width();
            ShopArt.icon(g, Icon.CHECK, middle - Icon.CHECK.width() * scale / 2, y + (STATE_PICTURE - Icon.CHECK.height() * scale) / 2, scale,
                    UiPalette.GREEN);
        } else {
            ShopArt.item(g, s.font(), Pictures.item(SPYGLASS), middle - STATE_PICTURE / 2, y, (float) STATE_PICTURE / ITEM, 0, 0);
        }
        Rect heading = new Rect(area.x(), y + STATE_PICTURE + Ui.WIDE, area.width(), Ui.Type.TITLE.height());
        Ui.text(g, s.font(), title, heading, Ui.Type.TITLE, Ui.Align.CENTER, calm ? UiPalette.GREEN : UiPalette.TEXT);
        if (!detail.isEmpty()) {
            Ui.text(g, s.font(), detail, new Rect(area.x(), heading.bottom() + Ui.SMALL, area.width(), GLYPH), Ui.Type.BODY, Ui.Align.CENTER,
                    UiPalette.MUTED);
        }
        s.hit(area, title, detail.isEmpty() ? List.of() : List.of(detail), null);
    }

    private static void tip(BetterUiScreen s, Tip tip, Rect area) {
        GuiGraphics g = s.graphics();
        Font font = s.font();
        Cause cause = tip.entry().cause();
        ShopArt.panel(g, area, UiPalette.HOVER, 0);
        int x = area.x() + PAD;
        if (tip.pictured()) {
            int size = area.height() >= TIP_PICTURE + 4 ? 2 : 1;
            ShopArt.item(g, font, tip.entry().picture(), x + (TIP_PICTURE - ITEM * size) / 2, area.y() + (area.height() - ITEM * size) / 2, size, 0, 0);
            x += TIP_PICTURE + PAD;
        }
        int y = area.y() + (area.height() - GLYPH - 2 - tip.lines().size() * LINE) / 2;
        ShopArt.text(g, font, Ui.fitting(font, List.of(TIP + ": " + cause.name(), TIP), area.right() - PAD - x), x, y, 1, UiPalette.TEXT);
        for (int i = 0; i < tip.lines().size(); i++) {
            ShopArt.text(g, font, tip.lines().get(i), x, y + GLYPH + 4 + i * LINE, 1, UiPalette.MUTED);
        }
        s.hit(area, TIP, lines(cause.name(), cause.why(), cause.fix()), null);
    }

    /** The label stays the same after a press, so the keyboard keeps its choice; the tooltip has the state. */
    private static void overlay(BetterUiScreen s, @Nullable Boolean on, Rect area) {
        GuiGraphics g = s.graphics();
        Font font = s.font();
        boolean hovered = s.pointed(area);
        String does = "Marks the heavy spots around you in color";
        if (on == null) {
            Ui.button(g, font, area, Icon.EYE, List.of("Show or hide heavy spots", "Heavy spots"), Look.QUIET, hovered);
        } else {
            Ui.button(g, font, area, null, List.of(""), Look.QUIET, hovered);
            int y = area.y() + (area.height() - GLYPH) / 2 + 1;
            ShopArt.icon(g, Icon.EYE, area.x() + PAD, y, 1, UiPalette.CYAN);
            int x = area.x() + PAD + Icon.EYE.width() + 4;
            Rect track = new Rect(area.right() - PAD - Ui.SWITCH_WIDTH, area.y() + (area.height() - Ui.SWITCH_HEIGHT) / 2,
                    Ui.SWITCH_WIDTH, Ui.SWITCH_HEIGHT);
            ShopArt.text(g, font, Ui.fitting(font, List.of("Show heavy spots in the world", "Show heavy spots", "Heavy spots"), track.x() - PAD - x),
                    x, y, 1, UiPalette.TEXT);
            Ui.toggle(g, track, on, true, hovered);
        }
        s.hit(area, OVERLAY, on == null ? List.of(does) : List.of(on ? "It is on now" : "It is off now", does), () -> s.action("lagwatch_overlay_toggle", ""));
    }

    /** From long to short; the server counts, so a wrong clock on this computer does not matter. */
    static List<String> ago(long seconds) {
        if (seconds < 60) {
            return List.of("just now");
        }
        long amount = seconds < 3_600 ? seconds / 60 : seconds < 86_400 ? seconds / 3_600 : seconds / 86_400;
        String unit = seconds < 3_600 ? "minute" : seconds < 86_400 ? "hour" : "day";
        return List.of(amount + " " + unit + (amount == 1 ? "" : "s") + " ago", amount + unit.substring(0, 1) + " ago");
    }

    private static List<String> lines(String... texts) {
        return Stream.of(texts).filter(text -> !text.isEmpty()).toList();
    }

    private static int summaryHeight(int lines) {
        return lines == 0 ? 0 : SUMMARY_GAP + lines * LINE - 2;
    }

    private static void centered(GuiGraphics g, Font font, String text, int middle, int y, float scale, int color) {
        ShopArt.text(g, font, text, middle - Math.round(font.width(text) * scale / 2), y, scale, color);
    }
}
