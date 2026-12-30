package com.senne.betterui;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/** The announcement of an event: its title tumbles in under its icon, which then flies up into the event bar. */
final class EventIntro {
    private static final float SECONDS = 3.95F;
    private static final int WHITE = 0xFFFFFF;
    private static final int GOLD = 0xFFB020;
    private static final int PRIZE = 0xFFD257;
    private static final int PLATE = 0xD70C0E18;
    private static final int SEPARATOR = 0x5A6070;

    // The letters are placed in mock-up pixels, this many to one font pixel.
    private static final int FONT_SIZE = 10;
    private static final int LETTER_HEIGHT = 13;
    private static final int CELL = 16;
    private static final int COLUMNS = 16;
    private static final char FIRST_GLYPH = '!';
    private static final char LAST_GLYPH = '~';
    private static final int GLYPH_ROWS = (LAST_GLYPH - FIRST_GLYPH) / COLUMNS + 1;
    private static final ResourceLocation GLYPHS =
            ResourceLocation.fromNamespaceAndPath("betterui", "event_intro_glyphs");
    private static final ResourceLocation FONT = ResourceLocation.withDefaultNamespace("textures/font/ascii.png");
    private static final ResourceLocation FRAME =
            ResourceLocation.withDefaultNamespace("advancements/challenge_frame_obtained");
    private static final ResourceLocation[] GLINT = new ResourceLocation[8];
    private static final int[] SPARK_COLORS = {0xFFD75A, 0xFFF3B8, 0xFF9D1C, 0x7FD4FF};
    private static final float[][] SPARKS = sparkSeeds();

    private static final int SHADE_CELL = 12;
    private static final int SHADE_COLUMNS = 42;
    private static final int SHADE_ROWS = 20;
    private static final float[][] SHADE = shadeGrid();

    static {
        for (int i = 0; i < GLINT.length; i++) {
            GLINT[i] = ResourceLocation.withDefaultNamespace("textures/particle/glitter_" + i + ".png");
        }
    }

    /** One letter of the title: its code point, its middle from the middle of the title and its advance. */
    private record Letter(int code, float x, int advance) {
    }

    private record Line(String text, int x, int y, int color) {
    }

    /** The plate under the title; {@code separator} is the place of the line between task and prize, or -1. */
    private record Plate(int width, int height, int separator, List<Line> lines) {
    }

    /** What stays the same between frames; {@code pixel} is the number of screen pixels of one title font pixel. */
    private record Layout(EventHudData data, int room, double scale, int pixel, List<Letter> title, Plate plate,
            ItemStack icon) {
    }

    @Nullable
    private static Layout layout;
    @Nullable
    private static int[] widths;

    private EventIntro() {
    }

    /**
     * Draws the announcement {@code seconds} after its start. The icon ends at {@code iconX, iconY}; with both at -1
     * there is no bar to fly to and it fades out where it is.
     */
    static void draw(GuiGraphics g, EventHudData data, float seconds, int iconX, int iconY) {
        if (seconds < 0 || seconds > SECONDS) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        Font font = client.font;
        double scale = client.getWindow().getGuiScale();
        if (widths == null) {
            widths = makeGlyphs();
        }
        if (layout == null || layout.data() != data || layout.room() != g.guiWidth() || layout.scale() != scale) {
            layout = layout(font, data, g.guiWidth(), scale);
        }
        float unit = (float) (Math.round(scale * FONT_SIZE / 3) / (FONT_SIZE * scale));
        int cx = g.guiWidth() / 2;
        // As high as the mock-up on a tall screen, and clear of the crosshair on a low one.
        int titleY = Math.clamp(g.guiHeight() / 2 - 65, 70, 115);

        shade(g, cx, titleY - 3, 0.36F * clamp(seconds / 0.4F) * (1 - clamp((seconds - 3.4F) / 0.4F)));
        title(g, font, layout, cx, titleY, seconds);
        sparks(g, cx, titleY - 115 * unit, unit, seconds);
        g.flush();
        icon(g, layout.icon(), cx, titleY - 140 * unit, iconX, iconY, seconds);
        plate(g, font, layout.plate(), cx, titleY + 28, seconds);
    }

    private static Layout layout(Font font, EventHudData data, int room, double scale) {
        int normal = Math.max(1, (int) Math.round(scale * FONT_SIZE / 3));
        int smallest = Math.min(normal, Math.max(1, (int) Math.round(scale * 2)));
        int screen = (int) ((room - 8) * scale);
        int[] codes = data.title().codePoints().toArray();
        int kept = codes.length;
        int total = advances(font, codes);
        while (total * smallest > screen && kept > 0) {
            kept--;
            codes = (data.title().substring(0, data.title().offsetByCodePoints(0, kept)).stripTrailing() + "...")
                    .codePoints().toArray();
            total = advances(font, codes);
        }
        int pixel = total == 0 ? normal : Math.clamp(screen / total, smallest, normal);
        List<Letter> title = new ArrayList<>(codes.length);
        float x = -total * FONT_SIZE / 2F;
        for (int code : codes) {
            int advance = advance(font, code) * FONT_SIZE;
            title.add(new Letter(code, x + advance / 2F, advance));
            x += advance;
        }
        return new Layout(data, room, scale, pixel, title, plate(font, data, room - 8), icon(data.icon()));
    }

    private static int advances(Font font, int[] codes) {
        int sum = 0;
        for (int code : codes) {
            sum += advance(font, code);
        }
        return sum;
    }

    // In font pixels, with one between the letters for their outline.
    private static int advance(Font font, int code) {
        if (code == ' ') {
            return 5;
        }
        if (baked(code)) {
            return widths[code - FIRST_GLYPH] + 1;
        }
        return font.width(Character.toString(code)) + 1;
    }

    private static boolean baked(int code) {
        return code >= FIRST_GLYPH && code <= LAST_GLYPH;
    }

    private static Plate plate(Font font, EventHudData data, int room) {
        String task = data.task();
        String prize = data.prize().isEmpty() ? ""
                : (data.kind().equals("ranking") ? "First place: " : "Reward: ") + data.prize();
        int taskWidth = font.width(task);
        int prizeWidth = font.width(prize);
        int one = prize.isEmpty() ? taskWidth + 18 : taskWidth + prizeWidth + 37;
        if (one <= room) {
            List<Line> lines = new ArrayList<>(2);
            lines.add(new Line(task, 9, 5, WHITE));
            if (!prize.isEmpty()) {
                lines.add(new Line(prize, taskWidth + 27, 5, PRIZE));
            }
            return new Plate(one, 17, prize.isEmpty() ? -1 : taskWidth + 17, lines);
        }
        List<String> wrapped = new ArrayList<>(Ui.wrap(font, task, room - 18, 2));
        int tasks = wrapped.size();
        if (!prize.isEmpty()) {
            wrapped.addAll(Ui.wrap(font, prize, room - 18, 2));
        }
        int wide = 0;
        for (String line : wrapped) {
            wide = Math.max(wide, font.width(line));
        }
        wide += 18;
        List<Line> lines = new ArrayList<>(wrapped.size());
        for (int i = 0; i < wrapped.size(); i++) {
            String text = wrapped.get(i);
            lines.add(new Line(text, (wide - font.width(text)) / 2, 5 + i * 10, i < tasks ? WHITE : PRIZE));
        }
        return new Plate(wide, 7 + wrapped.size() * 10, -1, lines);
    }

    private static ItemStack icon(String id) {
        ResourceLocation name = ResourceLocation.tryParse(id);
        return new ItemStack(name == null ? Items.CLOCK
                : BuiltInRegistries.ITEM.getOptional(name).orElse(Items.CLOCK));
    }

    private static void title(GuiGraphics g, Font font, Layout at, int cx, int cy, float t) {
        List<Letter> letters = at.title();
        if (letters.isEmpty()) {
            return;
        }
        float unit = (float) (at.pixel() / (FONT_SIZE * at.scale()));
        int gaps = Math.max(1, letters.size() - 1);
        // A long title keeps the same total stagger as a short one, so it is complete and gone in time.
        float in = Math.min(0.05F, 0.6F / gaps);
        float out = Math.min(0.02F, 0.24F / gaps);
        Letter head = letters.getFirst();
        float first = head.x();
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0);
        g.pose().scale(unit, unit, 1);
        for (int i = 0; i < letters.size(); i++) {
            Letter letter = letters.get(i);
            float u = (t - 0.35F - i * in) / 0.42F;
            float gone = clamp((t - 3.35F - i * out) / 0.25F);
            if (letter.code() == ' ' || u <= 0 || gone >= 1) {
                continue;
            }
            float pop = LevelUpMotion.back(u, 2.2F);
            float wave = (float) Math.sin(t * 4.2F - i * 0.5F) * 4 * clamp((t - 1.6F) / 0.4F);
            float sweep = Math.max(0, 1 - Math.abs((t - 1.9F) * 1300 - (letter.x() - first) - 60) / 80);
            float flash = Math.max(sweep * 0.8F, (1 - clamp((u - 0.55F) / 0.45F)) * 0.7F);
            float alpha = clamp(u * 3) * (1 - gone);
            float size = (2.1F - 1.1F * pop) * (1 - gone * 0.5F);
            if (alpha < 0.1F || size <= 0.02F) {
                continue;
            }
            g.pose().pushPose();
            g.pose().translate(letter.x(), -(1 - easeOut(u)) * 150 + wave - gone * 90, 0);
            g.pose().mulPose(Axis.ZP.rotationDegrees((1 - pop) * (i % 2 == 1 ? -38 : 44)));
            g.pose().scale(size, size, 1);
            if (baked(letter.code())) {
                glyph(g, letter.code() - FIRST_GLYPH, alpha, flash);
            } else {
                plainGlyph(g, font, letter, alpha);
            }
            g.pose().popPose();
        }
        g.pose().popPose();
    }

    private static void glyph(GuiGraphics g, int index, float alpha, float flash) {
        Matrix4f pose = g.pose().last().pose();
        VertexConsumer out = g.bufferSource().getBuffer(RenderType.text(GLYPHS));
        int pixels = widths[index] + 3;
        float halfWidth = pixels * FONT_SIZE / 2F;
        float halfHeight = LETTER_HEIGHT * FONT_SIZE / 2F;
        float across = COLUMNS * CELL;
        float down = 2 * GLYPH_ROWS * CELL;
        float u = index % COLUMNS * CELL;
        float v = index / COLUMNS * CELL;
        textured(out, pose, -halfWidth, -halfHeight, halfWidth, halfHeight, u / across, v / down,
                (u + pixels) / across, (v + LETTER_HEIGHT) / down, argb(alpha, WHITE));
        if (flash * alpha > 0) {
            float white = v + GLYPH_ROWS * CELL;
            textured(out, pose, -halfWidth, -halfHeight, halfWidth, halfHeight, u / across, white / down,
                    (u + pixels) / across, (white + LETTER_HEIGHT) / down, argb(flash * alpha, WHITE));
        }
    }

    // A letter outside the ASCII sheet is drawn by the game's font at the same size and place.
    private static void plainGlyph(GuiGraphics g, Font font, Letter letter, float alpha) {
        g.pose().translate(-letter.advance() / 2F + FONT_SIZE, -LETTER_HEIGHT * FONT_SIZE / 2F + FONT_SIZE, 0);
        g.pose().scale(FONT_SIZE, FONT_SIZE, 1);
        g.drawString(font, Character.toString(letter.code()), 0, 0, argb(alpha, GOLD));
    }

    private static void sparks(GuiGraphics g, float cx, float cy, float unit, float t) {
        Matrix4f pose = g.pose().last().pose();
        // One batch for each frame of the glint texture.
        for (int frame = 0; frame < GLINT.length; frame++) {
            VertexConsumer out = null;
            for (float[] spark : SPARKS) {
                float u = (t - 0.3F) / spark[2];
                if (u <= 0 || u >= 1 || (int) (u * 8) != frame) {
                    continue;
                }
                if (out == null) {
                    out = g.bufferSource().getBuffer(RenderType.text(GLINT[frame]));
                }
                float far = spark[1] * easeOut(u);
                float x = cx + (float) Math.cos(spark[0]) * far * unit;
                float y = cy + ((float) Math.sin(spark[0]) * far * 0.55F + u * u * 110) * unit;
                float half = spark[3] * 4 * unit;
                textured(out, pose, x - half, y - half, x + half, y + half, 0, 0, 1, 1,
                        0xFF000000 | SPARK_COLORS[(int) spark[4]]);
            }
        }
    }

    private static void icon(GuiGraphics g, ItemStack stack, int cx, float startY, int endX, int endY, float t) {
        if (t <= 0.1F) {
            return;
        }
        float leave = easeOut((t - 3.5F) / 0.45F);
        boolean flies = endX != -1 || endY != -1;
        float pop = LevelUpMotion.back((t - 0.1F) / 0.45F, 2.6F);
        float size = (flies ? 1.6F - 0.6F * leave : 1.6F * (1 - leave)) * pop;
        if (size <= 0.02F) {
            return;
        }
        float x = flies ? cx + (endX - cx) * leave : cx;
        float y = flies ? startY + (endY - startY) * leave : startY;
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().mulPose(Axis.ZP.rotationDegrees(-(float) Math.sin(t * 3) * 5 * (1 - leave)));
        g.pose().scale(size, size, 1);
        if (!flies && leave > 0) {
            RenderSystem.enableBlend();
            g.setColor(1, 1, 1, 1 - leave);
        }
        g.blitSprite(FRAME, -13, -13, 26, 26);
        g.setColor(1, 1, 1, 1);
        g.renderItem(stack, -8, -8);
        g.pose().popPose();
    }

    private static void plate(GuiGraphics g, Font font, Plate plate, int cx, int top, float t) {
        if (t <= 1.3F) {
            return;
        }
        float gone = clamp((t - 3.3F) / 0.25F);
        int wide = Math.round(plate.width() * LevelUpMotion.back((t - 1.3F) / 0.35F, 1.3F) * (1 - gone) / 2) * 2;
        if (wide <= 4) {
            return;
        }
        g.fill(cx - wide / 2, top, cx + wide / 2, top + plate.height(), PLATE);
        g.fill(cx - wide / 2, top, cx + wide / 2, top + 1, 0xFF000000 | GOLD);
        g.fill(cx - wide / 2, top + plate.height() - 1, cx + wide / 2, top + plate.height(), 0xFF000000 | GOLD);
        if (t <= 1.65F || gone > 0) {
            return;
        }
        int left = cx - plate.width() / 2;
        if (plate.separator() >= 0) {
            g.fill(left + plate.separator(), top + 4, left + plate.separator() + 1, top + 13, 0xFF000000 | SEPARATOR);
        }
        for (Line line : plate.lines()) {
            g.drawString(font, line.text(), left + line.x(), top + line.y(), 0xFF000000 | line.color());
        }
    }

    // A soft dark ellipse behind the announcement, so it reads against a bright sky.
    private static void shade(GuiGraphics g, int cx, int cy, float strength) {
        if (strength <= 0) {
            return;
        }
        VertexConsumer out = g.bufferSource().getBuffer(RenderType.gui());
        Matrix4f pose = g.pose().last().pose();
        for (int column = 0; column < SHADE_COLUMNS; column++) {
            for (int row = 0; row < SHADE_ROWS; row++) {
                shadeCorner(out, pose, cx, cy, column, row, strength);
                shadeCorner(out, pose, cx, cy, column, row + 1, strength);
                shadeCorner(out, pose, cx, cy, column + 1, row + 1, strength);
                shadeCorner(out, pose, cx, cy, column + 1, row, strength);
            }
        }
        g.flush();
    }

    private static void shadeCorner(VertexConsumer out, Matrix4f pose, int cx, int cy, int column, int row,
            float strength) {
        float x = cx + (column - SHADE_COLUMNS / 2) * SHADE_CELL;
        float y = cy + (row - SHADE_ROWS / 2) * SHADE_CELL;
        out.addVertex(pose, x, y, 0).setColor(argb(strength * SHADE[column][row], 0x08080E));
    }

    private static float[][] shadeGrid() {
        float rx = 200;
        float ry = 67;
        float[][] grid = new float[SHADE_COLUMNS + 1][SHADE_ROWS + 1];
        for (int column = 0; column <= SHADE_COLUMNS; column++) {
            for (int row = 0; row <= SHADE_ROWS; row++) {
                float x = (column - SHADE_COLUMNS / 2) * SHADE_CELL;
                float y = (row - SHADE_ROWS / 2) * SHADE_CELL;
                float radius = (float) Math.hypot(x / rx, y / ry);
                float slope = (float) Math.hypot(x / (rx * rx), y / (ry * ry));
                float outside = radius < 0.01F ? -ry : (radius - 1) * radius / slope;
                float soft = 1 / (1 + (float) Math.exp(outside / 10.3F));
                grid[column][row] = Math.max(0, soft - 0.01F) / 0.99F;
            }
        }
        return grid;
    }

    // Each spark: angle, speed, life, size and color.
    private static float[][] sparkSeeds() {
        Random random = new Random(3);
        float[][] seeds = new float[60][];
        for (int i = 0; i < seeds.length; i++) {
            seeds[i] = new float[] {random.nextFloat() * 6.28F, 200 + random.nextFloat() * 420,
                    0.5F + random.nextFloat() * 0.6F, 2 + random.nextInt(3), random.nextInt(SPARK_COLORS.length)};
        }
        return seeds;
    }

    /** Bakes the gold letters and their white copies once; returns the width of each letter in font pixels. */
    private static int[] makeGlyphs() {
        Minecraft client = Minecraft.getInstance();
        int[] measured = new int[LAST_GLYPH - FIRST_GLYPH + 1];
        NativeImage atlas = new NativeImage(COLUMNS * CELL, 2 * GLYPH_ROWS * CELL, true);
        try (InputStream in = client.getResourceManager().getResourceOrThrow(FONT).open();
                NativeImage sheet = NativeImage.read(in)) {
            int cell = sheet.getWidth() / 16;
            for (int index = 0; index < measured.length; index++) {
                int code = FIRST_GLYPH + index;
                boolean[][] ink = new boolean[9][8];
                int right = 0;
                for (int x = 0; x < 8; x++) {
                    for (int y = 0; y < 8; y++) {
                        if (sheet.getPixelRGBA((code & 15) * cell + x * cell / 8,
                                (code >> 4) * cell + y * cell / 8) >>> 24 != 0) {
                            // Bold: every pixel once more to the right.
                            ink[x][y] = true;
                            ink[x + 1][y] = true;
                            right = Math.max(right, x);
                        }
                    }
                }
                measured[index] = right + 2;
                bake(atlas, index % COLUMNS * CELL, index / COLUMNS * CELL, ink);
            }
        } catch (IOException e) {
            atlas.close();
            throw new UncheckedIOException(e);
        }
        client.getTextureManager().register(GLYPHS, new DynamicTexture(atlas));
        return measured;
    }

    // Outline all around, one font pixel of thickness below, then the face with a light top edge.
    private static void bake(NativeImage atlas, int left, int top, boolean[][] ink) {
        int white = top + GLYPH_ROWS * CELL;
        for (int x = 0; x < ink.length; x++) {
            for (int y = 0; y < ink[x].length; y++) {
                if (!ink[x][y]) {
                    continue;
                }
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dy = -1; dy <= 2; dy++) {
                        put(atlas, left + 1 + x + dx, top + 1 + y + dy, 0x2A1704);
                    }
                }
            }
        }
        int depth = FastColor.ARGB32.lerp(0.45F, 0xFF000000 | GOLD, 0xFF000000) & WHITE;
        for (int x = 0; x < ink.length; x++) {
            for (int y = 0; y < ink[x].length; y++) {
                if (ink[x][y]) {
                    put(atlas, left + 1 + x, top + 2 + y, depth);
                    put(atlas, left + 1 + x, white + 2 + y, WHITE);
                }
            }
        }
        for (int x = 0; x < ink.length; x++) {
            for (int y = 0; y < ink[x].length; y++) {
                if (!ink[x][y]) {
                    continue;
                }
                int face = FastColor.ARGB32.lerp(y / 7F, 0xFFFFF2B0, 0xFF000000 | GOLD);
                if (y == 0 || !ink[x][y - 1]) {
                    face = FastColor.ARGB32.lerp(0.55F, face, 0xFFFFFFFF);
                }
                put(atlas, left + 1 + x, top + 1 + y, face & WHITE);
                put(atlas, left + 1 + x, white + 1 + y, WHITE);
            }
        }
    }

    private static void put(NativeImage image, int x, int y, int rgb) {
        image.setPixelRGBA(x, y, FastColor.ABGR32.fromArgb32(0xFF000000 | rgb));
    }

    private static void textured(VertexConsumer out, Matrix4f pose, float x0, float y0, float x1, float y1,
            float u0, float v0, float u1, float v1, int color) {
        out.addVertex(pose, x0, y0, 0).setColor(color).setUv(u0, v0).setLight(LightTexture.FULL_BRIGHT);
        out.addVertex(pose, x0, y1, 0).setColor(color).setUv(u0, v1).setLight(LightTexture.FULL_BRIGHT);
        out.addVertex(pose, x1, y1, 0).setColor(color).setUv(u1, v1).setLight(LightTexture.FULL_BRIGHT);
        out.addVertex(pose, x1, y0, 0).setColor(color).setUv(u1, v0).setLight(LightTexture.FULL_BRIGHT);
    }

    private static float clamp(float value) {
        return LevelUpMotion.clamp(value);
    }

    private static float easeOut(float t) {
        float u = 1 - clamp(t);
        return 1 - u * u * u;
    }

    private static int argb(float seen, int rgb) {
        return (int) (clamp(seen) * 255) << 24 | rgb;
    }
}
