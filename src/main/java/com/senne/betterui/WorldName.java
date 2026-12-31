package com.senne.betterui;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/** A name laid out once to be drawn above a player, with the places of its pieces and of the bars around a name plate. */
final class WorldName {
    private static final int RUN = 5;
    // Five steps of the depth buffer at 32 blocks, from where a sneaking name shows, and too little to see from nearby.
    private static final float DEPTH = 0.25F;
    // Shared, because only the render thread draws names.
    private static final Matrix4f BEHIND = new Matrix4f();

    /** One of a badge, the runs of an icon, the player's letters or other text, at its distance from the left edge. */
    private record Part(float x, @Nullable BadgeRenderer.InWorld badge, int @Nullable [] icon, @Nullable WorldPlate letters,
            @Nullable FormattedCharSequence text) {
    }

    /** The dark background from {@code middle - half} to {@code middle + half}. */
    private record Bar(float middle, float half) {
    }

    final Component name;
    final int width;
    private final Font font;
    private final Language language = Language.getInstance();
    private final ChatConfig.Values config = ChatConfig.current();
    private final float advance;
    private final Part[] parts;
    private final Bar[] bars;

    WorldName(Font original, Component name, @Nullable NamePlates.Plate plate) {
        this.name = name;
        font = UiFonts.select(original);
        StringSplitter splitter = font.getSplitter();
        advance = splitter.stringWidth(name);
        List<NameBadges.Piece> pieces = NameBadges.pieces(name, plate);
        if (pieces.isEmpty()) {
            FormattedCharSequence text = name.getVisualOrderText();
            if (!NameGlint.gradient(NameBadges.playerName(text))) {
                width = font.width(name);
                parts = new Part[0];
                bars = new Bar[0];
                return;
            }
            pieces = List.of(new NameBadges.Piece(text, null, null, 0, null));
        }
        List<Part> placed = new ArrayList<>();
        List<Bar> dark = new ArrayList<>();
        NameBadges.Piece last = pieces.stream().anyMatch(piece -> piece.plate() != null) ? null : pieces.getLast();
        float[] bar = {-1};
        float end = NameBadges.place(splitter, pieces, (piece, x) -> {
            if (piece.badge() != null) {
                placed.add(new Part(x, BadgeRenderer.inWorld(piece.badge()), null, null, null));
            } else if (piece.icon() != null) {
                placed.add(new Part(x, null, runs(piece.icon()), null, null));
            } else if (piece.plate() != null) {
                WorldPlate letters = new WorldPlate(font, piece.text(), piece.plate());
                placed.add(new Part(x, null, null, letters, null));
                if (x > 0) {
                    dark.add(bar(bar[0], x));
                }
                bar[0] = x + letters.width();
            } else if (piece == last && NameGlint.gradient(NameBadges.playerName(piece.text()))) {
                FormattedCharSequence front = baked(NameBadges.beforePlayerName(piece.text()));
                float before = splitter.stringWidth(front);
                if (before > 0) {
                    placed.add(new Part(x, null, null, null, front));
                }
                placed.add(new Part(x + before, null, null, new WorldPlate(font, NameBadges.playerName(piece.text()), null), null));
            } else {
                placed.add(new Part(x, null, null, null, piece.text()));
            }
        });
        if (bar[0] < end) {
            dark.add(bar(bar[0], end + 1));
        }
        width = Mth.ceil(end);
        parts = placed.toArray(Part[]::new);
        bars = dark.toArray(Bar[]::new);
    }

    private static Bar bar(float from, float to) {
        return new Bar((from + to) / 2, (to - from) / 2);
    }

    private static int[] runs(NameBadges.Icon icon) {
        List<Integer> runs = new ArrayList<>();
        CosmeticBadges.paint((x1, y1, x2, y2, argb) -> runs.addAll(List.of(x1, y1, x2, y2, argb)), icon.codePoint(), icon.rgb(), 0, 0, 255);
        return runs.stream().mapToInt(Integer::intValue).toArray();
    }

    private static FormattedCharSequence baked(FormattedCharSequence text) {
        List<FormattedCharSequence> letters = new ArrayList<>();
        text.accept((index, style, codePoint) -> letters.add(FormattedCharSequence.codepoint(codePoint, style)));
        return FormattedCharSequence.composite(letters);
    }

    /** Whether the name would still be laid out with the same font, language and settings. */
    boolean current(Font original) {
        return font == UiFonts.select(original) && language == Language.getInstance() && config == ChatConfig.current();
    }

    /** Whether the font has got other letters since, which a font option does without a new language. */
    boolean resized() {
        return font.getSplitter().stringWidth(name) != advance;
    }

    /** Draws the name in a visible color, or returns false when vanilla draws it the same. */
    boolean draw(float x, float y, int color, Matrix4f pose, MultiBufferSource buffers, Font.DisplayMode mode, int background,
            int light) {
        if (parts.length == 0) {
            return false;
        }
        if (background != 0) {
            // Vanilla puts it last and in front, but mods that sort the render types then hide the badges behind it.
            Matrix4f behind = BEHIND.set(pose).translate(0, 0, -DEPTH);
            VertexConsumer buffer = plainQuads(buffers, mode);
            for (Bar bar : bars) {
                float middle = x + bar.middle;
                quad(buffer, behind, light, middle - bar.half, y - 1, middle + bar.half, y + 9, background);
            }
        }
        for (Part part : parts) {
            float at = x + part.x;
            if (part.badge != null) {
                part.badge.draw(at, y, color, pose, buffers, mode, light);
            } else if (part.icon != null) {
                icon(part.icon, at, y, color >>> 24, pose, buffers, mode, light);
            } else if (part.letters != null) {
                part.letters.draw(at, y, color, pose, buffers, mode, light);
            } else {
                font.drawInBatch(part.text, at, y, color, false, pose, buffers, mode, 0, light);
            }
        }
        return true;
    }

    private static void icon(int[] runs, float x, float y, int alpha, Matrix4f pose, MultiBufferSource buffers, Font.DisplayMode mode,
            int light) {
        VertexConsumer buffer = plainQuads(buffers, mode);
        for (int run = 0; run < runs.length; run += RUN) {
            float left = x + runs[run];
            float top = y + runs[run + 1];
            float right = x + runs[run + 2];
            float bottom = y + runs[run + 3];
            int color = MenuPainter.alpha(runs[run + 4], (runs[run + 4] >>> 24) * alpha / 255);
            quad(buffer, pose, light, left, top, right, bottom, color);
        }
    }

    private static VertexConsumer plainQuads(MultiBufferSource buffers, Font.DisplayMode mode) {
        return buffers.getBuffer(mode == Font.DisplayMode.SEE_THROUGH ? RenderType.textBackgroundSeeThrough() : RenderType.textBackground());
    }

    private static void quad(VertexConsumer buffer, Matrix4f pose, int light, float left, float top, float right, float bottom, int color) {
        BadgeRenderer.vertex(buffer, pose, left, top).setColor(color).setLight(light);
        BadgeRenderer.vertex(buffer, pose, left, bottom).setColor(color).setLight(light);
        BadgeRenderer.vertex(buffer, pose, right, bottom).setColor(color).setLight(light);
        BadgeRenderer.vertex(buffer, pose, right, top).setColor(color).setLight(light);
    }
}
