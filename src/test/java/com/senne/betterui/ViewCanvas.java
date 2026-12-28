package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.SheetGlyphInfo;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.senne.betterui.HubLayout.Rect;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/** Records what a view draws, after the pose, without a window. Needs {@link NativeMenuScreenTest#startClient}. */
final class ViewCanvas extends GuiGraphics {
    /** Every character is 6 wide, the last pixel is its spacing. */
    static final Font FONT = font(new Glyphs());

    private static final int GLYPH_WIDTH = 6;
    private static final int GLYPH_HEIGHT = 8;
    private static final int ITEM = 16;
    private static final int ITEM_Z = 150;
    private static final ResourceLocation ORB = ResourceLocation.withDefaultNamespace("textures/entity/experience_orb.png");

    final List<Text> texts = new ArrayList<>();
    final List<Fill> fills = new ArrayList<>();
    final List<Stack> stacks = new ArrayList<>();
    final List<Tip> tips = new ArrayList<>();
    private final Recorder recorder;
    @Nullable
    private final Rect viewport;

    record Text(String value, Rect area, int color, float scale, float z) {
    }

    record Fill(Rect area, int color, float z) {
    }

    record Stack(ItemStack stack, Rect area, float z) {
    }

    /** The tooltip hangs at this point; a host draws it after its clip, so {@link #all} leaves it out. */
    record Tip(List<String> lines, int x, int y) {
    }

    record Vertex(float x, float y, float z, int color) {
    }

    /** The place of a corner in the texture, from 0 to 1. */
    record Uv(float u, float v) {
    }

    /** Without a texture there are no uvs, else one per corner. */
    record Quad(RenderType type, List<Vertex> corners, List<Uv> uvs) {
        Rect area() {
            return span(corners.stream().map(corner -> new Vector3f(corner.x(), corner.y(), corner.z())).toList());
        }
    }

    /** Font asks for its glyphs per character, and a new FontSet each time made up nearly all the time of the tests. */
    static Font font(FontSet glyphs) {
        return new Font(id -> glyphs, false);
    }

    ViewCanvas() {
        this(new Recorder(), null);
    }

    /** Records only what a host draws while it clips to this viewport, so not its frame and scrollbar. */
    ViewCanvas(Rect viewport) {
        this(new Recorder(), viewport);
        recorder.recording = false;
    }

    private ViewCanvas(Recorder recorder, @Nullable Rect viewport) {
        super(Minecraft.getInstance(), recorder);
        this.recorder = recorder;
        this.viewport = viewport;
    }

    boolean shows(String value) {
        return texts.stream().anyMatch(text -> text.value().equals(value));
    }

    Text text(String value) {
        return texts.stream().filter(text -> text.value().equals(value)).findFirst()
                .orElseThrow(() -> new AssertionError("Missing: " + value + " in: " + joined()));
    }

    int color(String value) {
        return text(value).color();
    }

    String joined() {
        return String.join(" ", texts.stream().map(Text::value).toList());
    }

    boolean fills(Rect area, int color) {
        return fills.stream().anyMatch(fill -> fill.area().equals(area) && fill.color() == color);
    }

    /** Where an icon was drawn by {@link ShopArt#icon}, in any color and at any whole scale. */
    List<Rect> icons(ShopArt.Icon icon) {
        if (icon == ShopArt.Icon.XP) {
            return orbs().stream().map(Quad::area).toList();
        }
        Rect first = icon.runs().getFirst();
        List<Rect> found = new ArrayList<>();
        for (Fill fill : fills) {
            int scale = fill.area().height();
            int x = fill.area().x() - first.x() * scale;
            int y = fill.area().y() - first.y() * scale;
            if (icon.runs().stream().allMatch(run -> fills(new Rect(x + run.x() * scale, y + run.y() * scale,
                    run.width() * scale, scale), fill.color()))) {
                found.add(new Rect(x, y, icon.width() * scale, icon.height() * scale));
            }
        }
        return found;
    }

    /** The XP icon is not made of fills, but one quad with the orb of the game. */
    List<Quad> orbs() {
        return quads().stream().filter(quad -> quad.type() == RenderType.text(ORB)).toList();
    }

    /** What went straight to the buffer source, such as a glow, and gradients. */
    List<Quad> quads() {
        return recorder.meshes.stream().flatMap(mesh -> mesh.quads().stream()).toList();
    }

    List<Rect> all() {
        List<Rect> all = new ArrayList<>(texts.stream().map(Text::area).toList());
        all.addAll(fills.stream().map(Fill::area).toList());
        all.addAll(stacks.stream().map(Stack::area).toList());
        all.addAll(quads().stream().map(Quad::area).toList());
        return all;
    }

    void assertInside(Rect area) {
        for (Rect drawn : all()) {
            assertTrue(drawn.x() >= area.x() && drawn.y() >= area.y() && drawn.right() <= area.right() && drawn.bottom() <= area.bottom(),
                    drawn + " is outside " + area);
        }
    }

    void assertTextsApart() {
        for (int i = 0; i < texts.size(); i++) {
            for (Text other : texts.subList(i + 1, texts.size())) {
                Rect overlap = texts.get(i).area().intersect(other.area());
                assertTrue(overlap.width() == 0 || overlap.height() == 0, texts.get(i) + " covers " + other);
            }
        }
    }

    @Override
    public void fill(RenderType type, int left, int top, int right, int bottom, int z, int color) {
        if (recorder.recording && left != right && top != bottom) {
            fills.add(new Fill(area(left, top, right, bottom), color, depth(z)));
        }
    }

    @Override
    public int drawString(Font font, @Nullable String text, float x, float y, int color, boolean shadow) {
        return text == null ? 0 : write(text, font.width(text), x, y, color, shadow);
    }

    @Override
    public int drawString(Font font, FormattedCharSequence text, float x, float y, int color, boolean shadow) {
        StringBuilder value = new StringBuilder();
        text.accept((index, style, character) -> {
            value.appendCodePoint(character);
            return true;
        });
        return write(value.toString(), font.width(text), x, y, color, shadow);
    }

    @Override
    public void renderItem(ItemStack stack, int x, int y) {
        show(stack, x, y);
    }

    @Override
    public void renderItem(ItemStack stack, int x, int y, int seed) {
        show(stack, x, y);
    }

    @Override
    public void renderItem(ItemStack stack, int x, int y, int seed, int offset) {
        show(stack, x, y);
    }

    @Override
    public void renderItem(LivingEntity entity, ItemStack stack, int x, int y, int seed) {
        show(stack, x, y);
    }

    @Override
    public void renderFakeItem(ItemStack stack, int x, int y) {
        show(stack, x, y);
    }

    @Override
    public void renderFakeItem(ItemStack stack, int x, int y, int seed) {
        show(stack, x, y);
    }

    @Override
    public void renderComponentTooltip(Font font, List<Component> lines, int x, int y) {
        Rect point = area(x, y, x, y);
        tips.add(new Tip(lines.stream().map(Component::getString).toList(), point.x(), point.y()));
    }

    @Override
    public void flush() {
    }

    @Override
    public void enableScissor(int left, int top, int right, int bottom) {
        if (recorder.recording || !new Rect(left, top, right - left, bottom - top).equals(viewport)) {
            throw unrecorded("Clipping");
        }
        recorder.recording = true;
    }

    @Override
    public void disableScissor() {
        if (viewport == null || !recorder.recording) {
            throw unrecorded("Clipping");
        }
        recorder.recording = false;
    }

    @Override
    public void setColor(float red, float green, float blue, float alpha) {
        throw unrecorded("A tint");
    }

    @Override
    public void blit(ResourceLocation texture, int x, int y, int z, float u, float v, int width, int height, int textureWidth,
            int textureHeight) {
        throw unrecorded("A texture");
    }

    @Override
    public void blit(ResourceLocation texture, int x, int y, int width, int height, float u, float v, int uWidth, int vHeight,
            int textureWidth, int textureHeight) {
        throw unrecorded("A texture");
    }

    private static AssertionError unrecorded(String what) {
        return new AssertionError(what + " is not recorded by this canvas");
    }

    private int write(String value, int width, float x, float y, int color, boolean shadow) {
        if (recorder.recording && !value.isEmpty()) {
            // The font draws a color without alpha as opaque.
            int shown = (color & 0xFC000000) == 0 ? color | 0xFF000000 : color;
            texts.add(new Text(value, area(x, y, x + width, y + GLYPH_HEIGHT), shown, pose().last().pose().m00(), depth(0)));
        }
        return (int) (x + width) + (shadow ? 1 : 0);
    }

    private void show(ItemStack stack, int x, int y) {
        if (recorder.recording && !stack.isEmpty()) {
            stacks.add(new Stack(stack, area(x, y, x + ITEM, y + ITEM), depth(ITEM_Z)));
        }
    }

    private Rect area(float left, float top, float right, float bottom) {
        return span(List.of(placed(left, top, 0), placed(right, bottom, 0)));
    }

    private float depth(float z) {
        return placed(0, 0, z).z;
    }

    private Vector3f placed(float x, float y, float z) {
        return pose().last().pose().transformPosition(x, y, z, new Vector3f());
    }

    // Rounds the edges and not the size, so neighbours at half pixels do not start to overlap.
    private static Rect span(List<Vector3f> points) {
        int left = Math.round((float) points.stream().mapToDouble(Vector3f::x).min().orElseThrow());
        int top = Math.round((float) points.stream().mapToDouble(Vector3f::y).min().orElseThrow());
        int right = Math.round((float) points.stream().mapToDouble(Vector3f::x).max().orElseThrow());
        int bottom = Math.round((float) points.stream().mapToDouble(Vector3f::y).max().orElseThrow());
        return new Rect(left, top, right - left, bottom - top);
    }

    private static final class Recorder extends MultiBufferSource.BufferSource {
        private final List<Mesh> meshes = new ArrayList<>();
        private boolean recording = true;

        private Recorder() {
            super(null, new LinkedHashMap<>());
        }

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            Mesh mesh = new Mesh(type);
            if (recording) {
                meshes.add(mesh);
            }
            return mesh;
        }
    }

    private static final class Mesh implements VertexConsumer {
        private final RenderType type;
        private final List<Vertex> vertices = new ArrayList<>();
        private final List<Uv> uvs = new ArrayList<>();
        @Nullable
        private Vector3f uncolored;

        private Mesh(RenderType type) {
            this.type = type;
        }

        private List<Quad> quads() {
            assertTrue(uncolored == null && vertices.size() % 4 == 0, "Unfinished quad after " + vertices.size() + " vertices");
            assertTrue(uvs.isEmpty() || uvs.size() == vertices.size(), uvs.size() + " uvs for " + vertices.size() + " vertices");
            List<Quad> quads = new ArrayList<>();
            for (int i = 0; i < vertices.size(); i += 4) {
                quads.add(new Quad(type, List.copyOf(vertices.subList(i, i + 4)),
                        uvs.isEmpty() ? List.of() : List.copyOf(uvs.subList(i, i + 4))));
            }
            return quads;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            assertTrue(uncolored == null, "A vertex without a color");
            uncolored = new Vector3f(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            vertices.add(new Vertex(uncolored.x, uncolored.y, uncolored.z, FastColor.ARGB32.color(alpha, red, green, blue)));
            uncolored = null;
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            uvs.add(new Uv(u, v));
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }
    }

    private static final class Glyphs extends FontSet {
        private Glyphs() {
            super(null, Style.DEFAULT_FONT);
        }

        @Override
        public GlyphInfo getGlyphInfo(int character, boolean filterFishyGlyphs) {
            return new Glyph(GLYPH_WIDTH);
        }
    }

    private record Glyph(float advance) implements GlyphInfo {
        @Override
        public float getAdvance() {
            return advance;
        }

        @Override
        public BakedGlyph bake(Function<SheetGlyphInfo, BakedGlyph> stitcher) {
            throw new UnsupportedOperationException();
        }
    }
}
