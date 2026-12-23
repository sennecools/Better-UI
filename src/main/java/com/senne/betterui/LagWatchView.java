package com.senne.betterui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.senne.betterui.HubLayout.Rect;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/** Composes LagWatch: how the server runs, its recent tick times, and what costs the most in the player's own base. */
final class LagWatchView {
    static final int GAP = 10;
    static final int MAX_CAUSES = 5;
    static final int FULL_HEIGHT = 350;
    static final int FULL_STRIP = 90;
    static final int COMPACT_STRIP = 36;
    static final int STACKED_STRIP = 46;
    static final int MIN_GRAPH_WIDTH = 154;
    static final int MIN_GRAPH_HEIGHT = 100;
    static final int MIN_BASE_WIDTH = 200;
    static final int MAX_BASE_WIDTH = 230;
    static final int SIDE_BY_SIDE = MIN_BASE_WIDTH + GAP + MIN_GRAPH_WIDTH;
    private static final int STACKED_GRAPH_HEIGHT = 130;

    private static final double BUDGET = 50;
    private static final double CALM_SCALE = 60;
    private static final double SPIKE_SCALE = 100;
    private static final int MAX_SLOT = 12;
    private static final int PAD = 8;
    private static final int GLYPH = 8;
    private static final int LINE = 11;
    private static final int BLOCK = 13;
    private static final int BUTTON = 20;
    private static final int SCAN_Y = 22;
    private static final int SCAN_HEIGHT = 28;
    private static final int CAUSES_Y = SCAN_Y + SCAN_HEIGHT + 6;
    private static final int CAUSE_ROW = 27;
    private static final int MESSAGE = 27;
    private static final int ICON = 16;
    private static final int LARGE_ICON = 32;
    private static final int DOT = 6;
    private static final String SHOW = "Show in world";
    private static final String SHOW_SHORT = "Show";

    record Layout(Rect strip, Rect graph, Rect base) {
        /** Keeps the graph in view and lets a long base card scroll; the narrowest screens stack with the scan first. */
        static Layout of(int width, int viewportHeight, int baseHeight) {
            if (width < SIDE_BY_SIDE) {
                Rect strip = new Rect(0, 0, width, STACKED_STRIP);
                Rect base = new Rect(0, strip.bottom() + GAP, width, baseHeight);
                int top = base.bottom() + GAP;
                return new Layout(strip, new Rect(0, top, width, Math.max(STACKED_GRAPH_HEIGHT, viewportHeight - top)), base);
            }
            Rect strip = new Rect(0, 0, width, viewportHeight >= FULL_HEIGHT ? FULL_STRIP : COMPACT_STRIP);
            int top = strip.bottom() + GAP;
            int visible = Math.max(MIN_GRAPH_HEIGHT, viewportHeight - top);
            int baseWidth = Math.clamp(width - GAP - MIN_GRAPH_WIDTH, MIN_BASE_WIDTH, MAX_BASE_WIDTH);
            int graphWidth = width - GAP - baseWidth;
            return new Layout(strip, new Rect(0, top, graphWidth, visible),
                    new Rect(graphWidth + GAP, top, baseWidth, Math.max(visible, baseHeight)));
        }

        int height() {
            return Math.max(graph.bottom(), base.bottom());
        }
    }

    record Bar(Rect area, int color) {
    }

    /** Without a complete position from the server, {@code dimension} is null and the cause cannot be shown in the world. */
    record Cause(String name, String value, @Nullable ResourceLocation dimension, int x, int y, int z) {
        static Cause of(JsonObject finding) {
            String name = HubData.string(finding, "name");
            String value = HubData.string(finding, "value");
            OptionalDouble x = HubData.number(finding, "x");
            OptionalDouble y = HubData.number(finding, "y");
            OptionalDouble z = HubData.number(finding, "z");
            String dimension = HubData.string(finding, "dimension");
            if (x.isEmpty() || y.isEmpty() || z.isEmpty() || dimension.isEmpty()) {
                return new Cause(name, value, null, 0, 0, 0);
            }
            return new Cause(name, value, ResourceLocation.tryParse(dimension),
                    (int) x.getAsDouble(), (int) y.getAsDouble(), (int) z.getAsDouble());
        }

        String position() {
            if (dimension == null) {
                return "Position unknown";
            }
            return dimension.equals(Level.OVERWORLD.location()) ? coordinates()
                    : coordinates() + " · " + LimitsView.dimensionName(dimension.toString());
        }

        String coordinates() {
            return x + ", " + y + ", " + z;
        }

        boolean canHighlight(@Nullable ResourceLocation currentDimension) {
            return dimension != null && (currentDimension == null || dimension.equals(currentDimension));
        }

        String argument() {
            return dimension + " " + x + " " + y + " " + z;
        }
    }

    int draw(BetterUiScreen s, JsonObject root, int width, int height) {
        JsonObject lagWatch = HubData.section(root, "lagwatch");
        if (lagWatch == null) {
            int notice = PAD * 2 + LINE + GLYPH;
            s.card(0, 0, width, notice);
            s.text("LagWatch", PAD, PAD, width - PAD * 2, UiPalette.TEXT);
            s.text("Not available on this server", PAD, PAD + LINE, width - PAD * 2, UiPalette.MUTED);
            return notice;
        }
        List<Cause> causes = causes(lagWatch);
        String summary = HubData.string(lagWatch, "summary");
        Layout layout = Layout.of(width, height, baseHeight(!summary.isEmpty(), causes == null ? 0 : causes.size()));
        health(s, lagWatch, layout.strip());
        graph(s, lagWatch, layout.graph());
        base(s, lagWatch, summary, causes, layout.base());
        return layout.height();
    }

    static int baseHeight(boolean summary, int causes) {
        return CAUSES_Y + (summary ? BLOCK : 0) + (causes == 0 ? MESSAGE : BLOCK + causes * CAUSE_ROW) + BUTTON + PAD;
    }

    private static void health(BetterUiScreen s, JsonObject lagWatch, Rect strip) {
        OptionalDouble mspt = HubData.number(lagWatch, "mspt");
        OptionalDouble tps = HubData.number(lagWatch, "tps");
        boolean full = strip.height() == FULL_STRIP;
        boolean stacked = strip.height() == STACKED_STRIP;
        int x = full ? PAD * 2 + LARGE_ICON + 8 : PAD;
        int right = strip.width() - (full ? PAD * 2 : PAD);
        int y = full ? 33 : PAD;
        s.card(strip.x(), strip.y(), strip.width(), strip.height());
        if (full) {
            s.icon("minecraft:clock", PAD * 2 - 4, (strip.height() - LARGE_ICON) / 2, LARGE_ICON);
            s.text("Health Check", x, 15, right - x, UiPalette.MUTED);
            s.text(advice(mspt), x, 64, right - x, UiPalette.MUTED);
        }

        String rate = tps.isPresent() ? String.format(Locale.ROOT, "%.1f TPS", tps.getAsDouble()) : "";
        int rateWidth = s.font().width(rate);
        s.text(rate, right - rateWidth, y, rateWidth, UiPalette.TEXT);

        int color = mspt.isPresent() ? HubContent.msptColor(mspt.getAsDouble()) : UiPalette.DISABLED;
        int left = x + DOT + 4;
        int room = right - left - (rate.isEmpty() ? 0 : rateWidth + GAP);
        String verdict = verdict(HubData.string(lagWatch, "verdict"), mspt);
        String load = mspt.isPresent() ? String.format(Locale.ROOT, "%.1f of 50 ms per tick", mspt.getAsDouble()) : "";
        s.fill(x, y + 1, DOT, DOT, color);
        if (stacked || load.isEmpty()) {
            s.text(verdict, left, y, room, UiPalette.TEXT);
            s.text(load, left, y + LINE, right - left, UiPalette.MUTED);
        } else {
            String detail = " · " + load;
            int verdictWidth = Math.min(s.font().width(verdict), Math.max(0, room - s.font().width(detail)));
            s.text(verdict, left, y, verdictWidth, UiPalette.TEXT);
            s.text(detail, left + verdictWidth, y, room - verdictWidth, UiPalette.MUTED);
        }
        s.bar(x, full ? 50 : strip.height() - PAD - 4, right - x, mspt.orElse(0) / BUDGET, color);
    }

    // The server uses the short words of the Better-LagWatch dashboard, and an older one sends no verdict at all.
    static String verdict(String sent, OptionalDouble mspt) {
        return switch (sent) {
            case "Smooth" -> "Running smoothly";
            case "Lagging" -> "Running slowly";
            case "Heavy Lag" -> "Lagging heavily";
            case "" -> mspt.isEmpty() ? "Not measured yet" : mspt.getAsDouble() > BUDGET ? "Running slowly" : "Running smoothly";
            default -> sent;
        };
    }

    private static String advice(OptionalDouble mspt) {
        if (mspt.isEmpty()) {
            return "Tick times appear shortly after the server has started";
        }
        return mspt.getAsDouble() > BUDGET ? "Ticks take longer than their 50 ms budget, so the game slows down"
                : "Ticks fit within their 50 ms budget, so the game runs at full speed";
    }

    private static void graph(BetterUiScreen s, JsonObject lagWatch, Rect card) {
        int x = card.x() + PAD;
        int inner = card.width() - PAD * 2;
        int titleY = card.y() + PAD;
        s.card(card.x(), card.y(), card.width(), card.height());
        String title = "Tick Graph";
        int titleWidth = s.font().width(title);
        s.text(title, x, titleY, inner, UiPalette.TEXT);

        int headerRight = x + inner;
        URI viewer = HubData.webUri(HubData.string(lagWatch, "url"));
        if (viewer != null) {
            String link = "Web Viewer";
            int linkWidth = Math.min(s.font().width(link), inner - titleWidth - PAD);
            headerRight -= linkWidth;
            s.text(link, headerRight, titleY, linkWidth, UiPalette.CYAN);
            s.hit(headerRight - 4, titleY - 4, linkWidth + 8, GLYPH + 8, () -> ConfirmLinkScreen.confirmLinkNow(s, viewer, false));
            headerRight -= PAD * 2;
        }

        String gutter = "50 ms";
        int gutterWidth = s.font().width(gutter) + 4;
        Rect plot = new Rect(x + gutterWidth, card.y() + 24, inner - gutterWidth, card.height() - 46);
        List<Double> samples = samples(lagWatch);
        if (samples == null || samples.isEmpty()) {
            boolean older = samples == null && HubData.number(lagWatch, "mspt").isPresent();
            s.fill(x, plot.y(), inner, plot.height(), UiPalette.BACKDROP);
            s.text(older ? "No tick history" : "No ticks measured yet", x + 6, plot.y() + (plot.height() - GLYPH) / 2, inner - 12, UiPalette.MUTED);
            return;
        }

        String budget = "50 ms budget";
        int budgetX = headerRight - s.font().width(budget);
        if (budgetX - 12 >= x + titleWidth + PAD * 2) {
            s.fill(budgetX - 12, titleY + 3, 8, 1, UiPalette.TEXT);
            s.text(budget, budgetX, titleY, headerRight - budgetX, UiPalette.MUTED);
        }

        List<Double> shown = samples.subList(Math.max(0, samples.size() - plot.width()), samples.size());
        double peak = shown.stream().mapToDouble(Double::doubleValue).max().orElseThrow();
        double scale = peak <= CALM_SCALE ? CALM_SCALE : SPIKE_SCALE;
        int budgetY = plot.bottom() - barHeight(BUDGET, scale, plot.height());
        s.fill(plot.x(), plot.y(), plot.width(), plot.height(), UiPalette.BACKDROP);
        for (Bar bar : bars(shown, plot, scale)) {
            s.fill(bar.area().x(), bar.area().y(), bar.area().width(), bar.area().height(), bar.color());
        }
        s.fill(plot.x(), budgetY, plot.width(), 1, UiPalette.TEXT);
        s.text(gutter, x, budgetY - 3, gutterWidth - 4, UiPalette.MUTED);
        int zeroWidth = s.font().width("0");
        s.text("0", plot.x() - 4 - zeroWidth, plot.bottom() - GLYPH, zeroWidth, UiPalette.MUTED);

        boolean averaged = HubData.string(lagWatch, "samplesAveraged").equals("true");
        String count = shown.size() + (shown.size() == 1 ? " tick" : " ticks");
        String peakLabel = "Peak " + String.format(Locale.ROOT, peak < 100 ? "%.1f ms" : "%.0f ms", peak);
        String label = averaged ? "Recent tick averages" : "Last " + count;
        if (s.font().width(label) + s.font().width(peakLabel) + PAD > inner) {
            label = averaged ? "Averages" : count;
        }
        HubContent.pair(s, label, UiPalette.MUTED, peakLabel, UiPalette.TEXT, x, card.bottom() - PAD - GLYPH, inner);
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
            bars.add(new Bar(new Rect(left + space, plot.bottom() - height, right - left - space, height), HubContent.msptColor(samples.get(i))));
        }
        return bars;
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

    private static void base(BetterUiScreen s, JsonObject lagWatch, String summary, @Nullable List<Cause> causes, Rect card) {
        int x = card.x() + PAD;
        int inner = card.width() - PAD * 2;
        s.card(card.x(), card.y(), card.width(), card.height());
        s.text("Your Base", x, card.y() + PAD, inner, UiPalette.TEXT);
        scanButton(s, x, card.y() + SCAN_Y, inner);

        int y = card.y() + CAUSES_Y;
        if (!summary.isEmpty()) {
            s.text(summary, x, y, inner, UiPalette.MUTED);
            y += BLOCK;
        }
        if (causes == null) {
            s.text(summary.isEmpty() ? "No scan yet" : "No causes for your base yet", x, y, inner, UiPalette.TEXT);
            if (summary.isEmpty()) {
                s.text("See what costs the most", x, y + LINE, inner, UiPalette.MUTED);
            }
        } else if (causes.isEmpty()) {
            s.text("No costly spots", x, y, inner, UiPalette.TEXT);
            s.text("Your last scan looks good", x, y + LINE, inner, UiPalette.MUTED);
        } else {
            s.text("Top causes", x, y, inner, UiPalette.MUTED);
            y += BLOCK;
            for (int i = 0; i < causes.size(); i++) {
                if (i > 0) {
                    s.fill(x, y - 5, inner, 1, UiPalette.BORDER);
                }
                cause(s, causes.get(i), x, y, inner);
                y += CAUSE_ROW;
            }
        }
        s.button(HubContent.toggleOverlay(lagWatch).label(), x, card.bottom() - PAD - BUTTON, inner, true,
                () -> s.action("lagwatch_overlay_toggle", ""));
    }

    private static void scanButton(BetterUiScreen s, int x, int y, int width) {
        String label = "Scan My Base";
        int labelWidth = Math.min(s.font().width(label), width - ICON - 14);
        int left = x + (width - ICON - 6 - labelWidth) / 2;
        s.fill(x, y, width, SCAN_HEIGHT, UiPalette.CYAN);
        s.icon("minecraft:spyglass", left, y + (SCAN_HEIGHT - ICON) / 2, ICON);
        s.text(label, left + ICON + 6, y + (SCAN_HEIGHT - GLYPH) / 2, labelWidth, UiPalette.BACKDROP);
        s.hit(x, y, width, SCAN_HEIGHT, () -> s.action("lagwatch_scan", ""));
    }

    private static void cause(BetterUiScreen s, Cause cause, int x, int y, int width) {
        HubContent.pair(s, cause.name(), UiPalette.TEXT, cause.value(), UiPalette.ORANGE, x, y, width);
        Level level = Minecraft.getInstance().level;
        if (!cause.canHighlight(level == null ? null : level.dimension().location())) {
            String position = cause.dimension() == null ? cause.position()
                    : LimitsView.dimensionName(cause.dimension().toString()) + " · " + cause.coordinates();
            s.text(position, x, y + LINE, width, UiPalette.MUTED);
            return;
        }
        int room = width - GAP;
        String position = s.font().width(cause.position()) + s.font().width(SHOW_SHORT) <= room ? cause.position() : cause.coordinates();
        String show = s.font().width(position) + s.font().width(SHOW) <= room ? SHOW : SHOW_SHORT;
        HubContent.pair(s, position, UiPalette.MUTED, show, UiPalette.CYAN, x, y + LINE, width);
        s.hit(x, y - 2, width, LINE + GLYPH + 4, () -> {
            s.action("lagwatch_highlight", cause.argument());
            s.onClose();
        });
    }
}
