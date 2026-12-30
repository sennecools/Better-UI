package com.senne.betterui;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

/** What stands in the box under the event bar: the state of the running round, and its result with the podium. */
final class EventDetails {
    private static final int WHITE = 0xFFFFFFFF;
    private static final int NAME = 0xFFDDDDDD;
    private static final int HINT = 0xFFAAAAAA;
    private static final int PLACE = 0xFFFFFF55;
    private static final int GOLD = 0xFFFFD257;
    private static final int CHECK = 0xFF7DFF8A;
    private static final int FLASH = 0xFFFF55;
    private static final int LINE = 10;

    private static final int TILE_STEP = 25;
    private static final int TILE_MIN_STEP = 20;
    private static final int TILE_ROW = 21;
    private static final int MOST_TILE_ROWS = 4;
    /** Above this many targets the tiles get smaller, so the box stays low. */
    private static final int LARGE_TARGETS = 12;

    private static final int MOST_QUESTION_LINES = 6;
    private static final int MOST_TASK_LINES = 3;
    private static final int MOST_RESULT_LINES = 4;
    private static final int MOST_PRIZE_LINES = 3;

    private static final int PODIUM_HEIGHT = 58;
    private static final int PODIUM_STEP = 62;
    // First, second and third: where they stand, when their head pops and the colour of the place.
    private static final int[] PODIUM_COLUMN = {0, -1, 1};
    private static final float[] PODIUM_DELAY = {0.7F, 0.4F, 0.1F};
    private static final int[] PODIUM_COLOR = {GOLD, 0xFFDFE5EE, 0xFFE0955C};

    private static final float BURST_SECONDS = 1.5F;
    private static final int[] BURST_COLORS = {0xFFD75A, 0xFF9D1C, 0xFFF3B8};
    private static final float[][] LEFT_SPARKS = sparks(0);
    private static final float[][] RIGHT_SPARKS = sparks(1);
    private static final ResourceLocation[] SPARK_TEXTURES = new ResourceLocation[8];

    static {
        for (int i = 0; i < SPARK_TEXTURES.length; i++) {
            SPARK_TEXTURES[i] = ResourceLocation.withDefaultNamespace("textures/particle/spark_" + i + ".png");
        }
    }

    private enum Body {
        PODIUM, RESULT, RANKING, TARGETS, TASK, QUESTION, LETTERS
    }

    /** The targets as a grid; the counter stands behind the last row or, when that is full, on its own row. */
    record Grid(int size, int step, int perRow, int rows, boolean counterBelow) {
        int height() {
            return (rows + (counterBelow ? 1 : 0)) * (size + 4) + 2;
        }
    }

    private EventDetails() {
    }

    /** The height of the body, the padding under it included. */
    static int height(EventHudData data, int width) {
        Font font = Minecraft.getInstance().font;
        return switch (body(data, width)) {
            case PODIUM -> {
                int lines = data.kind().equals("ranking") || data.result().isBlank() ? 0 : result(font, data, width).size();
                yield PODIUM_HEIGHT + prizeExtra(font, data, width) + lines * LINE;
            }
            case RESULT -> 10 + result(font, data, width).size() * LINE;
            case RANKING -> 20;
            case TARGETS -> data.targets().size() == 1 ? 28
                    : grid(data.targets().size(), width, font.width(counter(data))).height();
            case TASK -> Math.max(20, 8 + task(font, data, width).size() * LINE);
            case QUESTION -> {
                List<String> lines = question(font, data, width);
                yield 7 + (lines.size() + (hintBelow(font, data, lines, width) ? 1 : 0)) * LINE;
            }
            case LETTERS -> {
                int rows = letterRows(data.prompt(), perRow(width)).size();
                yield 26 + (rows - 1) * TILE_ROW;
            }
        };
    }

    /**
     * Draws the body with its text origin at {@code x, y}. {@code flash} goes from 1 to 0 after the score or place changed,
     * {@code finishSeconds} counts from the end of the round and is -1 before that.
     */
    static void draw(GuiGraphics g, EventHudData data, int x, int y, int width, float flash, float finishSeconds) {
        Font font = Minecraft.getInstance().font;
        switch (body(data, width)) {
            case PODIUM -> {
                float since = Math.max(0, finishSeconds);
                podium(g, font, data, x, y, width, since);
                if (!data.kind().equals("ranking") && !data.result().isBlank()) {
                    centred(g, font, result(font, data, width), x, y + PODIUM_HEIGHT - 8 + prizeExtra(font, data, width),
                            width);
                }
                if (data.fireworks()) {
                    fireworks(g, x + width / 2, y, since);
                }
            }
            case RESULT -> centred(g, font, result(font, data, width), x, y + 2, width);
            case RANKING -> ranking(g, font, data, x, y, width, flash);
            case TARGETS -> targets(g, font, data, x, y, width, flash);
            case TASK -> taskBody(g, font, data, x, y, width, flash);
            case QUESTION -> questionBody(g, font, data, x, y, width);
            case LETTERS -> letters(g, font, data.prompt(), x, y, width);
        }
    }

    private static Body body(EventHudData data, int width) {
        if (data.phase().equals("finish")) {
            return data.standings().isEmpty() ? Body.RESULT : Body.PODIUM;
        }
        return switch (data.kind()) {
            case "ranking" -> Body.RANKING;
            case "finish" -> data.targets().isEmpty() ? Body.TASK : Body.TARGETS;
            case "trivia" -> Body.QUESTION;
            default -> {
                int rows = letterRows(data.prompt(), perRow(width)).size();
                yield rows > 0 && rows <= MOST_TILE_ROWS ? Body.LETTERS : Body.QUESTION;
            }
        };
    }

    private static void ranking(GuiGraphics g, Font font, EventHudData data, int x, int y, int width, float flash) {
        String you = "You " + data.score();
        String place = data.place() > 0 ? ordinal(data.place()) : "";
        int placeWidth = place.isEmpty() ? 0 : font.width(place) + 4;
        int own = font.width(you) + placeWidth;
        int right = x + width;
        flash(g, right - own - 3, y - 2, right + 2, y + 10, flash);
        if (!place.isEmpty()) {
            g.drawString(font, place, right - font.width(place), y, data.place() == 1 ? GOLD : PLACE);
        }
        g.drawString(font, you, right - own, y, WHITE);

        int room = width - own - 8;
        if (data.standings().isEmpty()) {
            g.drawString(font, Ui.fit(font, data.task(), room), x, y, HINT);
            return;
        }
        EventHudData.Standing leader = data.standings().getFirst();
        NoticeArt.head(g, uuid(leader.uuid()), x + 4, y + 4, 0.5F);
        String score = " " + leader.score();
        String name = Ui.fit(font, leader.name(), room - 11 - font.width(score));
        g.drawString(font, name + score, x + 11, y, NAME);
    }

    private static void targets(GuiGraphics g, Font font, EventHudData data, int x, int y, int width, float flash) {
        List<EventHudData.Target> targets = data.targets();
        String counter = counter(data);
        int counterX = x + width - font.width(counter);
        if (targets.size() == 1) {
            EventHudData.Target target = targets.getFirst();
            tile(g, font, target, x, y - 2, 22);
            g.drawString(font, Ui.fit(font, target.name(), counterX - x - 32), x + 27, y + 5, NAME);
            flash(g, counterX - 3, y + 3, x + width + 2, y + 15, flash);
            g.drawString(font, counter, counterX, y + 5, PLACE);
            return;
        }
        Grid grid = grid(targets.size(), width, font.width(counter));
        for (int i = 0; i < targets.size(); i++) {
            tile(g, font, targets.get(i), x + i % grid.perRow() * grid.step(), y - 2 + i / grid.perRow() * (grid.size() + 4),
                    grid.size());
        }
        int row = grid.rows() - (grid.counterBelow() ? 0 : 1);
        int textY = y - 2 + row * (grid.size() + 4) + (grid.size() - 8) / 2;
        flash(g, counterX - 3, textY - 2, x + width + 2, textY + 10, flash);
        g.drawString(font, counter, counterX, textY, PLACE);
    }

    static Grid grid(int targets, int width, int counterWidth) {
        int size = targets > LARGE_TARGETS ? 18 : 22;
        int step = size > 18 ? 26 : 20;
        int perRow = Math.max(1, (width - size) / step + 1);
        int rows = (targets + perRow - 1) / perRow;
        if (rows == 1 && targets * step + counterWidth > width) {
            // Keep a single row's counter beside it by giving up one column.
            perRow = Math.max(1, (width - counterWidth - size) / step + 1);
            rows = (targets + perRow - 1) / perRow;
        }
        int last = targets - (rows - 1) * perRow;
        return new Grid(size, step, perRow, rows, last * step + counterWidth > width);
    }

    private static void tile(GuiGraphics g, Font font, EventHudData.Target target, int x, int y, int size) {
        NoticeArt.box(g, target.done() ? "advancements/box_obtained" : "advancements/title_box", x, y, size, size);
        ResourceLocation id = ResourceLocation.tryParse(target.item());
        ItemStack stack = id == null || target.item().isEmpty() ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.get(id));
        if (!target.done()) {
            g.setColor(0.4F, 0.4F, 0.4F, 1);
        }
        if (stack.isEmpty()) {
            String initial = target.name().isEmpty() ? "?" : target.name().substring(0, target.name().offsetByCodePoints(0, 1));
            g.drawString(font, initial, x + (size - font.width(initial)) / 2, y + (size - 8) / 2, WHITE);
        } else {
            g.renderItem(stack, x + (size - 16) / 2, y + (size - 16) / 2);
        }
        g.setColor(1, 1, 1, 1);
        if (target.done()) {
            check(g, x + size - 9, y + size - 11);
        }
    }

    private static void check(GuiGraphics g, int x, int y) {
        g.pose().pushPose();
        g.pose().translate(0, 0, 200);
        for (int i = 0; i < 8; i++) {
            int row = i < 3 ? 3 + i : 7 - i;
            g.fill(x + i, y + row, x + i + 1, y + row + 2, CHECK);
        }
        g.pose().popPose();
    }

    private static String counter(EventHudData data) {
        if (data.goal() > 0) {
            return data.progress() + "/" + data.goal();
        }
        if (data.targets().isEmpty()) {
            return "";
        }
        return data.targets().stream().filter(EventHudData.Target::done).count() + "/" + data.targets().size();
    }

    private static List<String> task(Font font, EventHudData data, int width) {
        String counter = counter(data);
        int room = counter.isEmpty() ? width : width - font.width(counter) - 8;
        return Ui.wrap(font, data.task(), room, MOST_TASK_LINES);
    }

    private static void taskBody(GuiGraphics g, Font font, EventHudData data, int x, int y, int width, float flash) {
        List<String> lines = task(font, data, width);
        for (int i = 0; i < lines.size(); i++) {
            g.drawString(font, lines.get(i), x, y + i * LINE, WHITE);
        }
        String counter = counter(data);
        if (!counter.isEmpty()) {
            int counterX = x + width - font.width(counter);
            flash(g, counterX - 3, y - 2, x + width + 2, y + 10, flash);
            g.drawString(font, counter, counterX, y, PLACE);
        }
    }

    // A scramble that does not fit in tiles is asked like a question.
    private static List<String> question(Font font, EventHudData data, int width) {
        String question = data.prompt().isBlank() ? data.task() : data.prompt();
        return Ui.wrap(font, question, width, MOST_QUESTION_LINES);
    }

    private static String hint(EventHudData data) {
        return data.prompt().isBlank() ? "" : data.task();
    }

    private static boolean hintBelow(Font font, EventHudData data, List<String> lines, int width) {
        String hint = hint(data);
        return !hint.isEmpty() && (lines.isEmpty() || font.width(lines.getLast()) + 8 + font.width(hint) > width);
    }

    private static void questionBody(GuiGraphics g, Font font, EventHudData data, int x, int y, int width) {
        List<String> lines = question(font, data, width);
        for (int i = 0; i < lines.size(); i++) {
            g.drawString(font, lines.get(i), x, y + i * LINE, WHITE);
        }
        String hint = Ui.fit(font, hint(data), width);
        if (!hint.isEmpty()) {
            int row = lines.size() - (hintBelow(font, data, lines, width) ? 0 : 1);
            g.drawString(font, hint, x + width - font.width(hint), y + row * LINE, HINT);
        }
    }

    private static int perRow(int width) {
        return Math.max(1, (width + 2) / TILE_MIN_STEP);
    }

    /** The letters as rows of tiles; a space keeps one tile empty and words only break when one is longer than a row. */
    static List<String> letterRows(String prompt, int perRow) {
        List<String> rows = new ArrayList<>();
        StringBuilder row = new StringBuilder();
        for (String word : prompt.strip().split("\\s+")) {
            int[] letters = word.codePoints().toArray();
            int used = row.codePointCount(0, row.length());
            if (used > 0 && used + 1 + letters.length > perRow) {
                rows.add(row.toString());
                row.setLength(0);
            } else if (used > 0) {
                row.append(' ');
            }
            for (int letter : letters) {
                if (row.codePointCount(0, row.length()) == perRow) {
                    rows.add(row.toString());
                    row.setLength(0);
                }
                row.appendCodePoint(letter);
            }
        }
        if (!row.isEmpty()) {
            rows.add(row.toString());
        }
        return rows;
    }

    private static void letters(GuiGraphics g, Font font, String prompt, int x, int y, int width) {
        List<String> rows = letterRows(prompt, perRow(width));
        int longest = rows.stream().mapToInt(row -> row.codePointCount(0, row.length())).max().orElse(1);
        int step = longest < 2 ? TILE_STEP : Math.min(TILE_STEP, (width - 18) / (longest - 1));
        for (int line = 0; line < rows.size(); line++) {
            int[] letters = rows.get(line).codePoints().toArray();
            int top = y - 1 + line * TILE_ROW;
            for (int i = 0; i < letters.length; i++) {
                if (letters[i] == ' ') {
                    continue;
                }
                int left = x + i * step;
                NoticeArt.box(g, "advancements/box_unobtained", left, top, 18, 18);
                String letter = Character.toString(letters[i]);
                g.drawString(font, letter, left + (20 - font.width(letter)) / 2, top + 5, WHITE);
            }
        }
    }

    private static List<String> result(Font font, EventHudData data, int width) {
        return Ui.wrap(font, data.result().isBlank() ? "No winner" : data.result(), width, MOST_RESULT_LINES);
    }

    private static void centred(GuiGraphics g, Font font, List<String> lines, int x, int y, int width) {
        for (int i = 0; i < lines.size(); i++) {
            g.drawString(font, lines.get(i), x + (width - font.width(lines.get(i))) / 2, y + i * LINE, WHITE);
        }
    }

    private static int podiumStep(int width) {
        return Math.min(PODIUM_STEP, (width - 56) / 2);
    }

    private static List<String> prize(Font font, EventHudData.Standing standing, int width) {
        return standing.prize().isBlank() ? List.of()
                : Ui.wrap(font, standing.prize(), podiumStep(width) - 2, MOST_PRIZE_LINES);
    }

    private static int prizeExtra(Font font, EventHudData data, int width) {
        int most = 1;
        for (EventHudData.Standing standing : data.standings()) {
            most = Math.max(most, prize(font, standing, width).size());
        }
        return (most - 1) * LINE;
    }

    private static void podium(GuiGraphics g, Font font, EventHudData data, int x, int y, int width, float since) {
        float q = since - 0.3F;
        int middle = x + (width + 4) / 2;
        List<EventHudData.Standing> standings = data.standings();
        for (int i = 0; i < standings.size(); i++) {
            if (q <= PODIUM_DELAY[i]) {
                continue;
            }
            EventHudData.Standing standing = standings.get(i);
            int cx = middle + PODIUM_COLUMN[i] * podiumStep(width);
            float size = LevelUpMotion.back((q - PODIUM_DELAY[i]) / 0.4F, 2);
            NoticeArt.head(g, uuid(standing.uuid()), cx, y + 13, size * (i == 0 ? 4F / 3 : 1));
            String place = ordinal(i + 1);
            g.drawString(font, place, cx - font.width(place) / 2, y + 27, PODIUM_COLOR[i]);
            List<String> prize = prize(font, standing, width);
            for (int line = 0; line < prize.size(); line++) {
                g.drawString(font, prize.get(line), cx - font.width(prize.get(line)) / 2, y + 38 + line * LINE, WHITE);
            }
        }
    }

    private static void fireworks(GuiGraphics g, int middle, int y, float since) {
        int reach = Math.min(135, g.guiWidth() / 2 - 24);
        burst(g, since - 1.0F, middle - reach, y + 27, LEFT_SPARKS);
        burst(g, since - 1.2F, middle + reach, y + 23, RIGHT_SPARKS);
        g.flush();
    }

    private static void burst(GuiGraphics g, float since, float cx, float cy, float[][] sparks) {
        if (since <= 0 || since >= BURST_SECONDS) {
            return;
        }
        float u = since / BURST_SECONDS;
        float seen = 1 - Math.max(0, u - 0.6F) / 0.4F;
        // The game's text shader drops anything fainter.
        if (seen < 0.1F) {
            return;
        }
        float rest = 1 - Math.min(1, u * 1.5F);
        float out = 1 - rest * rest * rest;
        Matrix4f pose = g.pose().last().pose();
        VertexConsumer buffer = g.bufferSource().getBuffer(RenderType.text(SPARK_TEXTURES[Math.min(7, (int) ((1 - u) * 8))]));
        for (int i = 0; i < sparks.length; i++) {
            float x = cx + sparks[i][0] * out;
            float y = cy + sparks[i][1] * out + u * u * 110 / 3;
            float half = i % 4 == 0 ? 16 / 3F : 4;
            int color = (int) (seen * 255) << 24 | BURST_COLORS[i % BURST_COLORS.length];
            vertex(buffer, pose, x - half, y - half, 0, 0, color);
            vertex(buffer, pose, x - half, y + half, 0, 1, color);
            vertex(buffer, pose, x + half, y + half, 1, 1, color);
            vertex(buffer, pose, x + half, y - half, 1, 0, color);
        }
    }

    // Where each spark of a burst ends, in GUI pixels from its middle.
    private static float[][] sparks(int seed) {
        Random random = new Random(seed);
        float[][] sparks = new float[46][];
        for (int i = 0; i < sparks.length; i++) {
            float angle = random.nextFloat() * 6.283F;
            float reach = 50 * (i % 3 == 0 ? 0.2F + random.nextFloat() * 0.4F : 0.72F + random.nextFloat() * 0.28F);
            sparks[i] = new float[] {(float) Math.cos(angle) * reach, (float) Math.sin(angle) * reach};
        }
        return sparks;
    }

    private static void vertex(VertexConsumer out, Matrix4f pose, float x, float y, float u, float v, int color) {
        out.addVertex(pose, x, y, 0).setColor(color).setUv(u, v).setLight(LightTexture.FULL_BRIGHT);
    }

    private static void flash(GuiGraphics g, int left, int top, int right, int bottom, float flash) {
        if (flash > 0) {
            g.fill(left, top, right, bottom, (int) (110 * Math.min(1, flash)) << 24 | FLASH);
        }
    }

    static String ordinal(int place) {
        int lastTwo = place % 100;
        String suffix = lastTwo >= 11 && lastTwo <= 13 ? "th" : switch (place % 10) {
            case 1 -> "st";
            case 2 -> "nd";
            case 3 -> "rd";
            default -> "th";
        };
        return place + suffix;
    }

    private static UUID uuid(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException malformed) {
            return new UUID(0, 0);
        }
    }
}
