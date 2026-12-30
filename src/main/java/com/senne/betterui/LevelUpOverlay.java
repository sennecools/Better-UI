package com.senne.betterui;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Locale;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/**
 * The level-up above the crosshair: the letters tumble in, XP orbs fly into the old level, the new one slams in with
 * glint particles, and a plate names what it unlocked.
 */
@EventBusSubscriber(modid = "betterui", value = Dist.CLIENT)
final class LevelUpOverlay {
    private static final LevelUpQueue QUEUE = new LevelUpQueue();

    private static final String WORD = "Level";
    // The letters of the glyph texture, one column each.
    private static final String LETTERS = "Levl0123456789MIESTON";
    private static final int CELL = 16;
    private static final int LABEL_ROW = 0;
    private static final int OLD_ROW = 1;
    private static final int NEW_ROW = 2;
    private static final int WHITE_ROW = 3;
    private static final int OLD_TOP = 0xE8EDF5;
    private static final int OLD_BOTTOM = 0x93A0B8;
    // Mock-up pixels per font pixel, and the height of a letter image in font pixels.
    private static final int FONT_SIZE = 10;
    private static final int LETTER_HEIGHT = 13;
    private static final int WHITE = 0xFFFFFF;
    private static final int PLATE = 0xD70C0E18;
    private static final int PLAIN_FROM = 0xC4D0F5;
    private static final int PLAIN_TO = 0x7F97FF;
    static final int SHADE_WIDTH = 144;
    static final int SHADE_HEIGHT = 64;
    // How much higher the shade of a milestone is.
    private static final float MILESTONE_STRETCH = 1.8F;
    // Mock-up pixels from the middle of the level to the lower edge of the cards.
    private static final int CARDS_REACH = 180;
    // From there to the upper edge of the letters without a title.
    private static final int LETTERS_REACH = 73;
    private static final int SCREEN_EDGE = 4;
    // How long the box of an event takes to make room, and to come back at the end.
    private static final float FOLD_SECONDS = 0.25F;
    /** Without animations a milestone stands as it is after this many seconds, its letters before their wave starts. */
    static final float STILL = 5.9F;
    static final float STILL_LETTERS = 2;
    // The hotbar with the hearts above it.
    private static final int HOTBAR = 42;
    // Just above what the soft edge still has at the border of its grid, so that border is fully clear.
    private static final float SHADE_FLOOR = 0.045F;

    private static final ResourceLocation GLYPHS = ResourceLocation.fromNamespaceAndPath("betterui", "level_up_glyphs");
    private static final ResourceLocation FONT = ResourceLocation.withDefaultNamespace("textures/font/ascii.png");
    private static final ResourceLocation ORB = ResourceLocation.withDefaultNamespace("textures/entity/experience_orb.png");
    private static final ResourceLocation[] GLINT = new ResourceLocation[8];

    static {
        for (int i = 0; i < GLINT.length; i++) {
            GLINT[i] = ResourceLocation.withDefaultNamespace("textures/particle/glitter_" + i + ".png");
        }
    }

    /** The one glyph texture with the colors it has now, the pixels of each letter and its width in font pixels. */
    private record Glyphs(DynamicTexture texture, boolean[][][] inks, int[] widths, LevelPalette palette) {
    }

    @Nullable
    private static Glyphs glyphs;
    private static List<Integer> effectColors = List.of();
    private static LevelPalette palette = LevelPalette.GOLD;
    @Nullable
    private static ItemStack nameTag;

    private LevelUpOverlay() {
    }

    @SubscribeEvent
    static void onClientSetup(FMLClientSetupEvent event) {
        NoticeHandlers.level(data -> {
            LevelUpQueue.Notice notice = LevelUpQueue.read(data);
            if (notice != null) {
                QUEUE.add(notice, Util.getMillis());
            }
        });
    }

    @SubscribeEvent
    static void onRegisterLayers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(ResourceLocation.fromNamespaceAndPath("betterui", "level_up"), LevelUpOverlay::render);
    }

    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        QUEUE.clear();
    }

    private static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft client = Minecraft.getInstance();
        LevelUpQueue.Frame frame = QUEUE.frame(client.screen != null, Util.getMillis());
        if (frame != null && !client.options.hideGui) {
            draw(g, client.font, frame.notice(), frame.seconds());
        }
    }

    /** How far the box of an event that reaches down to {@code bottom} folds in for the level-up, from 0 to 1. */
    static float foldsEvent(int bottom) {
        Minecraft client = Minecraft.getInstance();
        LevelUpQueue.Frame frame = client.screen != null ? null : QUEUE.showing(Util.getMillis());
        if (frame == null) {
            return 0;
        }
        float fold = foldsEvent(frame, client.getWindow().getGuiScaledHeight(), unit(), bottom);
        return ChatConfig.chatAnimations() ? fold : (float) Math.ceil(fold);
    }

    static float foldsEvent(LevelUpQueue.Frame frame, int guiHeight, float unit, int bottom) {
        LevelUpQueue.Notice notice = frame.notice();
        int reach = notice.milestone() ? MilestoneTitle.REACH : LETTERS_REACH;
        if (bottom <= middle(notice, guiHeight, unit) - (int) Math.ceil(reach * unit)) {
            return 0;
        }
        float left = notice.endMillis() / 1000F - frame.seconds();
        return LevelUpMotion.clamp(Math.min(frame.seconds(), left) / FOLD_SECONDS);
    }

    // A font pixel is a whole number of screen pixels; on GUI scale 3 the mock-up is matched exactly.
    private static float unit() {
        float scale = (float) Minecraft.getInstance().getWindow().getGuiScale();
        return Math.round(scale * FONT_SIZE / 3) / (FONT_SIZE * scale);
    }

    // The room for the bar of an event is always kept, so one that comes or goes never moves the level-up.
    private static int middle(LevelUpQueue.Notice notice, int guiHeight, float unit) {
        return notice.milestone() ? milestoneMiddle(guiHeight, EventOverlay.BAR_BOTTOM, unit)
                : Math.max(40, guiHeight / 2 - 62);
    }

    static void draw(GuiGraphics g, Font font, LevelUpQueue.Notice notice, float seconds) {
        boolean still = notice.milestone() && !ChatConfig.chatAnimations();
        float t = still ? STILL : seconds;
        float letters = still ? STILL_LETTERS : seconds;
        if (!notice.effectColors().equals(effectColors)) {
            effectColors = notice.effectColors();
            palette = LevelPalette.of(effectColors);
        }
        int[] width = glyphs(palette);
        LevelUpMotion.Pace pace = LevelUpMotion.Pace.of(notice);
        float unit = unit();
        int cx = g.guiWidth() / 2;
        int cy = middle(notice, g.guiHeight(), unit);
        float left = 1 - LevelUpMotion.leaving(t, pace);
        float dark = 50 * LevelUpMotion.clamp(t / 0.4F) * left;
        if (notice.milestone()) {
            shade(g, cx, cy - Math.round(6 * unit), dark, MILESTONE_STRETCH);
            if (!still && notice.rewards().fireworks()) {
                LevelMilestoneOverlay.fireworks(g, font, cx, cy, unit, notice, palette, t, left);
            }
        } else {
            shade(g, cx, cy + Math.round(7 * unit), dark, 1);
        }

        String old = Integer.toString(notice.oldLevel());
        String now = Integer.toString(notice.level());
        float wordWidth = width(width, WORD) + advance(4);
        float nowWidth = width(width, now);
        float from = -(wordWidth + nowWidth) / 2;
        float number = from + wordWidth + nowWidth / 2;
        float first = from + advance(width[0]) / 2F;

        g.pose().pushPose();
        g.pose().translate(cx, cy, 0);
        g.pose().scale(unit, unit, 1);
        ring(g, number, t, pace);
        orbs(g, number, t, pace);
        float x = from;
        for (int i = 0; i < WORD.length(); i++) {
            float step = advance(width[LETTERS.indexOf(WORD.charAt(i))]);
            letter(g, WORD.charAt(i), LABEL_ROW, width,
                    LevelUpMotion.word(i, x + step / 2, x + step / 2 - first, letters, pace));
            x += step;
        }
        float oldX = number - width(width, old) / 2F;
        for (int i = 0; i < old.length(); i++) {
            float step = advance(width[LETTERS.indexOf(old.charAt(i))]);
            letter(g, old.charAt(i), OLD_ROW, width, LevelUpMotion.oldDigit(i, oldX + step / 2, t));
            oldX += step;
        }
        x = from + wordWidth;
        for (int i = 0; i < now.length(); i++) {
            float step = advance(width[LETTERS.indexOf(now.charAt(i))]);
            letter(g, now.charAt(i), NEW_ROW, width,
                    LevelUpMotion.newDigit(i, WORD.length() + 1 + i, x + step / 2, x + step / 2 - first, letters, pace));
            x += step;
        }
        if (!still) {
            sparks(g, number, t, pace);
        }
        g.pose().popPose();
        g.flush();
        if (notice.milestone()) {
            LevelMilestoneOverlay.draw(g, font, cx, cy, unit, notice, palette, t, left);
        } else if (!notice.unlocks().isEmpty()) {
            unlockPlate(g, font, cx, cy + Math.round(92 * unit), notice, t);
        }
    }

    /** The middle of a milestone: its title stays below the event, unless that puts the cards over the hotbar. */
    static int milestoneMiddle(int guiHeight, int eventBottom, float unit) {
        int above = SCREEN_EDGE + (int) Math.ceil(MilestoneTitle.REACH * unit);
        int free = Math.max(above, guiHeight / 2 - 62);
        int lowest = guiHeight - HOTBAR - (int) Math.ceil(CARDS_REACH * unit);
        return Math.max(free, Math.min(eventBottom + above, lowest));
    }

    /** How far the title of a milestone moves on after a letter, in font pixels. */
    static int titleAdvance(char c) {
        return glyphs.widths()[LETTERS.indexOf(c)] + 1;
    }

    /** A letter in the colors of the level number, {@code size} units for each font pixel. */
    static void titleLetter(GuiGraphics g, char c, float size, LevelUpMotion.Letter at) {
        letter(g, c, NEW_ROW, glyphs.widths(), new LevelUpMotion.Letter(at.x(), at.y(), at.scale() * size / FONT_SIZE,
                at.angle(), at.alpha(), at.flash()));
    }

    private static int advance(int width) {
        return (width + 1) * FONT_SIZE;
    }

    private static int width(int[] width, String text) {
        int sum = 0;
        for (int i = 0; i < text.length(); i++) {
            sum += advance(width[LETTERS.indexOf(text.charAt(i))]);
        }
        return sum;
    }

    private static void letter(GuiGraphics g, char c, int row, int[] width, @Nullable LevelUpMotion.Letter at) {
        if (at == null || at.alpha() <= 0 || at.scale() <= 0.02F) {
            return;
        }
        int column = LETTERS.indexOf(c);
        int pixels = width[column] + 3;
        float halfWidth = pixels * FONT_SIZE / 2F;
        float halfHeight = LETTER_HEIGHT * FONT_SIZE / 2F;
        g.pose().pushPose();
        g.pose().translate(at.x(), at.y(), 0);
        g.pose().mulPose(Axis.ZP.rotationDegrees(at.angle()));
        g.pose().scale(at.scale(), at.scale(), 1);
        Matrix4f pose = g.pose().last().pose();
        VertexConsumer out = g.bufferSource().getBuffer(RenderType.text(GLYPHS));
        glyph(out, pose, column, row, pixels, halfWidth, halfHeight, argb(at.alpha(), WHITE));
        if (at.flash() * at.alpha() > 0) {
            glyph(out, pose, column, WHITE_ROW, pixels, halfWidth, halfHeight, argb(at.flash() * at.alpha(), WHITE));
        }
        g.pose().popPose();
    }

    private static void glyph(VertexConsumer out, Matrix4f pose, int column, int row, int pixels, float halfWidth,
            float halfHeight, int color) {
        float u = column * CELL;
        float v = row * CELL;
        float across = LETTERS.length() * CELL;
        float down = (WHITE_ROW + 1) * CELL;
        textured(out, pose, -halfWidth, -halfHeight, halfWidth, halfHeight,
                u / across, v / down, (u + pixels) / across, (v + LETTER_HEIGHT) / down, color);
    }

    private static void ring(GuiGraphics g, float number, float t, LevelUpMotion.Pace pace) {
        VertexConsumer out = g.bufferSource().getBuffer(RenderType.gui());
        Matrix4f pose = g.pose().last().pose();
        for (LevelUpMotion.Dot dot : LevelUpMotion.ring(number, t, pace)) {
            int color = argb(dot.alpha(), palette.light());
            float x = dot.x() - dot.size() / 2F;
            float y = dot.y() - dot.size() / 2F;
            out.addVertex(pose, x, y, 0).setColor(color);
            out.addVertex(pose, x, y + dot.size(), 0).setColor(color);
            out.addVertex(pose, x + dot.size(), y + dot.size(), 0).setColor(color);
            out.addVertex(pose, x + dot.size(), y, 0).setColor(color);
        }
    }

    private static void orbs(GuiGraphics g, float number, float t, LevelUpMotion.Pace pace) {
        VertexConsumer out = g.bufferSource().getBuffer(RenderType.text(ORB));
        Matrix4f pose = g.pose().last().pose();
        for (LevelUpMotion.Orb orb : LevelUpMotion.orbs(number, t, pace)) {
            int red = (int) ((Math.sin(orb.colorTime() * 9) + 1) / 2 * 204);
            int blue = (int) ((Math.sin(orb.colorTime() * 9 + 4) + 1) * 25.5);
            float u = orb.frame() % 4 / 4F;
            float v = orb.frame() / 4 / 4F;
            textured(out, pose, orb.x() - 24, orb.y() - 24, orb.x() + 24, orb.y() + 24, u, v, u + 0.25F, v + 0.25F,
                    0xFF000000 | red << 16 | 0xFF00 | blue);
        }
    }

    private static void sparks(GuiGraphics g, float number, float t, LevelUpMotion.Pace pace) {
        var sparks = LevelUpMotion.sparks(number, t, pace, palette);
        Matrix4f pose = g.pose().last().pose();
        // One batch for each frame of the glint texture.
        for (int frame = 0; frame < GLINT.length; frame++) {
            VertexConsumer out = null;
            for (LevelUpMotion.Spark spark : sparks) {
                if (spark.frame() != frame) {
                    continue;
                }
                if (out == null) {
                    out = g.bufferSource().getBuffer(RenderType.text(GLINT[frame]));
                }
                float half = spark.size() * 4;
                textured(out, pose, spark.x() - half, spark.y() - half, spark.x() + half, spark.y() + half,
                        0, 0, 1, 1, 0xFF000000 | spark.rgb());
            }
        }
    }

    private static void textured(VertexConsumer out, Matrix4f pose, float x0, float y0, float x1, float y1,
            float u0, float v0, float u1, float v1, int color) {
        out.addVertex(pose, x0, y0, 0).setColor(color).setUv(u0, v0).setLight(LightTexture.FULL_BRIGHT);
        out.addVertex(pose, x0, y1, 0).setColor(color).setUv(u0, v1).setLight(LightTexture.FULL_BRIGHT);
        out.addVertex(pose, x1, y1, 0).setColor(color).setUv(u1, v1).setLight(LightTexture.FULL_BRIGHT);
        out.addVertex(pose, x1, y0, 0).setColor(color).setUv(u1, v0).setLight(LightTexture.FULL_BRIGHT);
    }

    /** The widths of the letters. Their one texture is made on the first call and only drawn over for other colors. */
    private static int[] glyphs(LevelPalette wanted) {
        if (glyphs == null) {
            glyphs = makeGlyphs(wanted);
        } else if (!glyphs.palette().equals(wanted)) {
            bake(glyphs.texture().getPixels(), glyphs.inks(), wanted);
            glyphs.texture().upload();
            glyphs = new Glyphs(glyphs.texture(), glyphs.inks(), glyphs.widths(), wanted);
        }
        return glyphs.widths();
    }

    private static Glyphs makeGlyphs(LevelPalette wanted) {
        Minecraft client = Minecraft.getInstance();
        int[] measured = new int[LETTERS.length()];
        boolean[][][] inks = new boolean[LETTERS.length()][][];
        NativeImage atlas = new NativeImage(LETTERS.length() * CELL, (WHITE_ROW + 1) * CELL, true);
        try (InputStream in = client.getResourceManager().getResourceOrThrow(FONT).open();
                NativeImage sheet = NativeImage.read(in)) {
            int cell = sheet.getWidth() / 16;
            for (int column = 0; column < LETTERS.length(); column++) {
                char c = LETTERS.charAt(column);
                boolean[][] shape = MilestoneTitle.shape(c);
                if (shape != null) {
                    measured[column] = shape.length;
                    inks[column] = shape;
                    continue;
                }
                boolean[][] ink = new boolean[9][8];
                int right = 0;
                for (int x = 0; x < 8; x++) {
                    for (int y = 0; y < 8; y++) {
                        if (sheet.getPixelRGBA((c & 15) * cell + x * cell / 8, (c >> 4) * cell + y * cell / 8) >>> 24 != 0) {
                            // Bold: every pixel once more to the right.
                            ink[x][y] = true;
                            ink[x + 1][y] = true;
                            right = Math.max(right, x);
                        }
                    }
                }
                measured[column] = right + 2;
                inks[column] = ink;
            }
        } catch (IOException e) {
            atlas.close();
            throw new UncheckedIOException(e);
        }
        bake(atlas, inks, wanted);
        DynamicTexture texture = new DynamicTexture(atlas);
        client.getTextureManager().register(GLYPHS, texture);
        return new Glyphs(texture, inks, measured, wanted);
    }

    private static void bake(NativeImage atlas, boolean[][][] inks, LevelPalette colors) {
        for (int column = 0; column < inks.length; column++) {
            int left = column * CELL;
            bake(atlas, left, LABEL_ROW, inks[column], colors.wordTop(), colors.primary(), colors.dark());
            bake(atlas, left, OLD_ROW, inks[column], OLD_TOP, OLD_BOTTOM, colors.dark());
            bake(atlas, left, NEW_ROW, inks[column], colors.numberTop(), colors.secondary(), colors.dark());
            bake(atlas, left, WHITE_ROW, inks[column], WHITE, WHITE, WHITE);
        }
    }

    // Outline all around, one font pixel of thickness below, then the face with a light top edge.
    private static void bake(NativeImage atlas, int left, int row, boolean[][] ink, int light, int full,
            int outline) {
        int top = row * CELL;
        if (row != WHITE_ROW) {
            for (int x = 0; x < ink.length; x++) {
                for (int y = 0; y < ink[x].length; y++) {
                    if (!ink[x][y]) {
                        continue;
                    }
                    for (int dx = -1; dx <= 1; dx++) {
                        for (int dy = -1; dy <= 2; dy++) {
                            put(atlas, left + 1 + x + dx, top + 1 + y + dy, outline);
                        }
                    }
                }
            }
        }
        for (int x = 0; x < ink.length; x++) {
            for (int y = 0; y < ink[x].length; y++) {
                if (ink[x][y]) {
                    int depth = row == WHITE_ROW ? WHITE : FastColor.ARGB32.lerp(0.45F, full, 0) & WHITE;
                    put(atlas, left + 1 + x, top + 2 + y, depth);
                }
            }
        }
        for (int x = 0; x < ink.length; x++) {
            for (int y = 0; y < ink[x].length; y++) {
                if (!ink[x][y]) {
                    continue;
                }
                int face = WHITE;
                if (row != WHITE_ROW) {
                    face = FastColor.ARGB32.lerp(y / 7F, light, full);
                    if (y == 0 || !ink[x][y - 1]) {
                        face = FastColor.ARGB32.lerp(0.55F, face, WHITE);
                    }
                }
                put(atlas, left + 1 + x, top + 1 + y, face & WHITE);
            }
        }
    }

    private static void put(NativeImage image, int x, int y, int rgb) {
        image.setPixelRGBA(x, y, FastColor.ABGR32.fromArgb32(0xFF000000 | rgb));
    }

    private static void unlockPlate(GuiGraphics g, Font font, int cx, int top, LevelUpQueue.Notice notice, float t) {
        float open = LevelUpMotion.clamp((t - LevelUpMotion.SLAM - 0.25F) / 0.35F);
        if (open <= 0) {
            return;
        }
        float gone = LevelUpMotion.clamp((t - 4.1F) / 0.3F);
        LevelUpQueue.Unlock first = notice.unlocks().get(0);
        String lead = "New " + first.label().toLowerCase(Locale.ROOT) + ":";
        String more = notice.unlocks().size() > 1 ? " +" + (notice.unlocks().size() - 1) + " more" : "";
        int room = g.guiWidth() - 16 - 28 - font.width(lead) - font.width(more);
        // Bold adds a pixel to every letter.
        String name = Ui.fit(font, first.name(), room - first.name().length());
        int from = first.colors().isEmpty() ? PLAIN_FROM : first.colors().get(0);
        int to = first.colors().isEmpty() ? PLAIN_TO : first.colors().get(first.colors().size() - 1);
        Component styled = gradient(name, from, to).withStyle(style -> style.withBold(true));
        int full = 28 + font.width(lead) + font.width(styled) + font.width(more);
        int wide = Math.round(full * LevelUpMotion.back(open, 1.3F) * (1 - gone) / 2) * 2;
        if (wide <= 3) {
            return;
        }
        g.fill(cx - wide / 2, top, cx + wide / 2, top + 16, PLATE);
        g.fill(cx - wide / 2, top, cx + wide / 2, top + 1, 0xFF000000 | palette.primary());
        g.fill(cx - wide / 2, top + 15, cx + wide / 2, top + 16, 0xFF000000 | palette.primary());
        if (open < 1 || gone > 0) {
            return;
        }
        int x = cx - full / 2;
        if (nameTag == null) {
            nameTag = new ItemStack(Items.NAME_TAG);
        }
        g.pose().pushPose();
        g.pose().translate(x + 4, top + 2, 0);
        g.pose().scale(0.75F, 0.75F, 1);
        g.renderItem(nameTag, 0, 0);
        g.pose().popPose();
        g.drawString(font, lead, x + 18, top + 5, 0xFF000000 | WHITE);
        int afterName = x + 18 + font.width(lead) + 3;
        g.drawString(font, styled, afterName, top + 5, 0xFF000000 | WHITE);
        g.drawString(font, more, afterName + font.width(styled), top + 5, 0xFF000000 | WHITE);
    }

    private static MutableComponent gradient(String text, int from, int to) {
        MutableComponent out = Component.empty();
        int[] letters = text.codePoints().toArray();
        for (int i = 0; i < letters.length; i++) {
            float place = letters.length == 1 ? 0 : (float) i / (letters.length - 1);
            out.append(Component.literal(Character.toString(letters[i]))
                    .withColor(FastColor.ARGB32.lerp(place, from, to) & WHITE));
        }
        return out;
    }

    // A soft dark ellipse behind the text, so it reads against a bright sky and the world still shows through.
    private static void shade(GuiGraphics g, int cx, int cy, float strength, float stretch) {
        if (strength < 1) {
            return;
        }
        VertexConsumer buffer = g.bufferSource().getBuffer(RenderType.gui());
        Matrix4f pose = g.pose().last().pose();
        int cell = 8;
        for (int x = -SHADE_WIDTH; x < SHADE_WIDTH; x += cell) {
            for (int y = -SHADE_HEIGHT; y < SHADE_HEIGHT; y += cell) {
                corner(buffer, pose, cx, cy, x, y, strength, stretch);
                corner(buffer, pose, cx, cy, x, y + cell, strength, stretch);
                corner(buffer, pose, cx, cy, x + cell, y + cell, strength, stretch);
                corner(buffer, pose, cx, cy, x + cell, y, strength, stretch);
            }
        }
        g.flush();
    }

    private static void corner(VertexConsumer buffer, Matrix4f pose, int cx, int cy, int x, int y, float strength,
            float stretch) {
        buffer.addVertex(pose, cx + x, cy + y * stretch, 0).setColor((int) (strength * shadeAt(x, y)) << 24 | 0x080A12);
    }

    /** How dark the shade is at a place from its middle, from 0 to 1. */
    static float shadeAt(int x, int y) {
        float rx = 113;
        float ry = 35;
        float radius = (float) Math.hypot(x / rx, y / ry);
        float slope = (float) Math.hypot(x / (rx * rx), y / (ry * ry));
        float outside = radius < 0.01F ? -ry : (radius - 1) * radius / slope;
        float soft = 1 / (1 + (float) Math.exp(outside / 9));
        return Math.max(0, soft - SHADE_FLOOR) / (1 - SHADE_FLOOR);
    }

    private static int argb(float seen, int rgb) {
        return (int) (LevelUpMotion.clamp(seen) * 255) << 24 | rgb;
    }
}
