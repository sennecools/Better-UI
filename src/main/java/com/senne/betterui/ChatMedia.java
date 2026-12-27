package com.senne.betterui;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.slf4j.Logger;

/** Remote chat images, loaded in the background and kept as textures while they are in use. */
@EventBusSubscriber(modid = "betterui", value = Dist.CLIENT)
public final class ChatMedia {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long MAX_MEMORY = 256L * 1024 * 1024;
    private static final int MAX_ENTRIES = 512;
    private static final int MAX_PENDING = 64;
    private static final int MAX_PRELOADING = EmotePreload.MAX_LOADING;
    private static final int MAX_UNPUBLISHED = 2;
    private static final int MAX_SIDE = 512;
    // The picker draws emotes at 16 pixels, which is 64 at GUI scale 4.
    private static final int MAX_EMOTE_SIDE = 64;
    // Lets every animation in a chat full of them fit in memory at once.
    private static final long MAX_IMAGE_MEMORY = 32L * 1024 * 1024;
    // Leaves the rest of the memory and entries to the images people send.
    private static final long MAX_PRELOAD_MEMORY = MAX_MEMORY / 2;
    private static final int MAX_PRELOAD_ENTRIES = MAX_ENTRIES - MAX_PENDING;
    private static final long IN_USE_MILLIS = 1000;
    private static final int THREADS = 4;
    private static final long FIRST_RETRY_MILLIS = 30_000;
    private static final int MAX_RETRY_DOUBLINGS = 6;
    // Minecraft's own task queue is emptied without running anything on disconnect.
    private static final Queue<Loaded> LOADED = new ArrayBlockingQueue<>(MAX_PENDING + MAX_PRELOADING);
    // Ordered by last use. This and the fields below belong to the render thread.
    private static final LinkedHashMap<String, Entry> ENTRIES = new LinkedHashMap<>(16, 0.75F, true);
    private static long memory;
    private static int pending;
    private static int preloading;

    /** Where an image loads: emotes preload apart from what is on screen, so that neither waits for the other. */
    enum Lane {
        SCREEN("media", THREADS), PRELOAD("preload", MAX_PRELOADING);

        final ExecutorService workers;
        // Held from before decoding until published, so results cannot pile up while the client does not tick.
        private final Semaphore unpublished = new Semaphore(MAX_UNPUBLISHED);
        private final Object decoding = new Object();

        Lane(String name, int threads) {
            workers = Executors.newFixedThreadPool(threads, Thread.ofPlatform().daemon().name("Better-UI " + name + " ", 0).factory());
        }

        /** A decoder that waits for its turn in this lane; {@link #published} must follow every image it returns. */
        <T> ChatMediaStore.Decoder<T> limited(ChatMediaStore.Decoder<T> decoder) {
            return bytes -> {
                unpublished.acquireUninterruptibly();
                try {
                    // One at a time, since a small file can decode to many megabytes.
                    synchronized (decoding) {
                        return decoder.decode(bytes);
                    }
                } catch (Throwable failed) {
                    unpublished.release();
                    throw failed;
                }
            };
        }

        void published() {
            unpublished.release();
        }
    }

    // Created on the first load, because an HTTP client starts its own thread.
    private static final class Store {
        static final ChatMediaStore INSTANCE = new ChatMediaStore(
                FMLPaths.GAMEDIR.get().resolve("betterui").resolve("media-cache"), 128L * 1024 * 1024, 2048, Duration.ofSeconds(20));
    }

    private static final class Entry {
        final String url;
        @Nullable
        Frame frame;
        boolean loading;
        int failures;
        long retryAt;
        long usedAt;

        Entry(String url) {
            this.url = url;
        }
    }

    enum State {
        MISSING, LOADING, READY, FAILED
    }

    private record Loaded(Entry entry, Lane lane, @Nullable Decoded decoded) {
    }

    /** Frames ready to upload, in native memory that must be closed. */
    private record Decoded(List<NativeImage> frames, ChatImage.Timing timing) {
        int width() {
            return frames.getFirst().getWidth();
        }

        int height() {
            return frames.getFirst().getHeight();
        }

        long memory() {
            return ChatMedia.memory(width(), height(), frames.size());
        }

        void close() {
            frames.forEach(NativeImage::close);
        }
    }

    private ChatMedia() {
    }

    /** The image to draw this frame, or null while it is loading or unavailable; ask again every frame. */
    @Nullable
    public static Frame get(@Nullable String url) {
        RenderSystem.assertOnRenderThread();
        Entry entry = ENTRIES.get(url);
        if (entry == null) {
            if (!ChatUrls.media(url) && !ChatUrls.isHead(url)) {
                return null;
            }
            entry = new Entry(url);
        }
        entry.usedAt = Util.getMillis();
        if (entry.frame == null && !entry.loading && pending < MAX_PENDING && entry.usedAt >= entry.retryAt) {
            ENTRIES.put(url, entry);
            start(entry, Lane.SCREEN);
        }
        return entry.frame;
    }

    /** Loads an emote that is not on screen yet. */
    static void preload(String url) {
        RenderSystem.assertOnRenderThread();
        if (canPreload() && ChatUrls.emote(url) && !ENTRIES.containsKey(url)) {
            Entry entry = new Entry(url);
            ENTRIES.put(url, entry);
            start(entry, Lane.PRELOAD);
        }
    }

    static State state(String url) {
        Entry entry = ENTRIES.get(url);
        if (entry == null) {
            return State.MISSING;
        }
        if (entry.frame != null) {
            return State.READY;
        }
        return entry.loading ? State.LOADING : State.FAILED;
    }

    static boolean canPreload() {
        return preloading < MAX_PRELOADING && memory < MAX_PRELOAD_MEMORY && ENTRIES.size() < MAX_PRELOAD_ENTRIES;
    }

    // Emotes stay, since they belong to the catalog and not to the server that was left.
    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ENTRIES.values().removeIf(entry -> {
            if (ChatUrls.emote(entry.url)) {
                return false;
            }
            release(entry);
            return true;
        });
    }

    // Runs between frames, so nothing is evicted halfway through drawing, and also in the menus after a logout.
    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        for (Loaded loaded = LOADED.poll(); loaded != null; loaded = LOADED.poll()) {
            publish(loaded);
        }
    }

    private static void start(Entry entry, Lane lane) {
        entry.loading = true;
        count(lane, 1);
        lane.workers.execute(() -> {
            Decoded decoded = null;
            try {
                decoded = Store.INSTANCE.load(entry.url, lane.limited(bytes -> decode(entry.url, bytes)));
            } catch (IOException | RuntimeException failed) {
                URI uri = URI.create(entry.url);
                // Leaves out the query, which holds the signature of a Discord attachment.
                LOGGER.warn("Could not load chat image {}{}: {}", uri.getHost(), uri.getRawPath(), failed.toString());
            } finally {
                // Never full, because every load is counted until it is published.
                LOADED.add(new Loaded(entry, lane, decoded));
            }
        });
    }

    private static void count(Lane lane, int change) {
        if (lane == Lane.PRELOAD) {
            preloading += change;
        } else {
            pending += change;
        }
    }

    private static Decoded decode(String url, byte[] bytes) throws IOException {
        ChatImage.Animation animation = ChatImage.decode(bytes);
        BufferedImage first = animation.frames().getFirst();
        double scale = scale(first.getWidth(), first.getHeight(), animation.frames().size(),
                ChatUrls.emote(url) ? MAX_EMOTE_SIDE : MAX_SIDE);
        List<NativeImage> frames = new ArrayList<>();
        try {
            for (BufferedImage frame : animation.frames()) {
                frames.add(scaled(frame, scale));
            }
            return new Decoded(frames, animation.timing());
        } catch (Throwable failed) {
            frames.forEach(NativeImage::close);
            throw failed;
        }
    }

    static double scale(int width, int height, int frames, int maxSide) {
        double side = (double) maxSide / Math.max(width, height);
        double area = (double) MAX_IMAGE_MEMORY / memory(width, height, frames);
        return Math.min(1, Math.min(side, Math.sqrt(area)));
    }

    // Every frame, plus the texture.
    static long memory(int width, int height, int frames) {
        return 4L * width * height * (frames + 1);
    }

    /** Copies an image for uploading, averaging its pixels when it gets smaller. */
    private static NativeImage scaled(BufferedImage image, double scale) {
        int fullWidth = image.getWidth();
        int fullHeight = image.getHeight();
        int width = Math.max(1, (int) Math.round(fullWidth * scale));
        int height = Math.max(1, (int) Math.round(fullHeight * scale));
        NativeImage pixels = new NativeImage(width, height, false);
        for (int y = 0; y < height; y++) {
            int top = y * fullHeight / height;
            int rows = (y + 1) * fullHeight / height - top;
            int[] argb = (int[]) image.getRaster().getDataElements(0, top, fullWidth, rows, null);
            for (int x = 0; x < width; x++) {
                int left = x * fullWidth / width;
                int right = (x + 1) * fullWidth / width;
                pixels.setPixelRGBA(x, y, average(argb, fullWidth, rows, left, right));
            }
        }
        return pixels;
    }

    // Weighted by alpha, so that transparent pixels do not darken the edges.
    private static int average(int[] argb, int stride, int rows, int left, int right) {
        int alpha = 0;
        int red = 0;
        int green = 0;
        int blue = 0;
        for (int row = 0; row < rows; row++) {
            for (int x = left; x < right; x++) {
                int color = argb[row * stride + x];
                int weight = FastColor.ARGB32.alpha(color);
                alpha += weight;
                red += weight * FastColor.ARGB32.red(color);
                green += weight * FastColor.ARGB32.green(color);
                blue += weight * FastColor.ARGB32.blue(color);
            }
        }
        if (alpha == 0) {
            return FastColor.ABGR32.fromArgb32(argb[left]);
        }
        int opacity = rounded(alpha, rows * (right - left));
        return FastColor.ABGR32.color(opacity, rounded(blue, alpha), rounded(green, alpha), rounded(red, alpha));
    }

    private static int rounded(int sum, int count) {
        return (sum + count / 2) / count;
    }

    private static void publish(Loaded loaded) {
        Entry entry = loaded.entry;
        Decoded decoded = loaded.decoded;
        count(loaded.lane, -1);
        entry.loading = false;
        boolean wanted = ENTRIES.get(entry.url) == entry;
        if (wanted && decoded != null && makeRoom(decoded.memory())) {
            entry.failures = 0;
            entry.frame = new Frame(decoded);
            memory += decoded.memory();
        } else {
            entry.retryAt = Util.getMillis() + retryDelay(entry.failures++);
            if (decoded != null) {
                decoded.close();
            }
        }
        if (decoded != null) {
            loaded.lane.published();
        }
        if (ENTRIES.size() > MAX_ENTRIES) {
            release(ENTRIES.pollFirstEntry().getValue());
        }
    }

    // Refuses the new image over evicting one on screen, which would only be loaded again right away.
    private static boolean makeRoom(long bytes) {
        long now = Util.getMillis();
        Iterator<Entry> oldest = ENTRIES.values().iterator();
        while (memory + bytes > MAX_MEMORY && oldest.hasNext()) {
            Entry entry = oldest.next();
            if (entry.frame == null) {
                continue;
            }
            if (now - entry.usedAt < IN_USE_MILLIS) {
                return false;
            }
            release(entry);
            oldest.remove();
        }
        return memory + bytes <= MAX_MEMORY;
    }

    static long retryDelay(int earlierFailures) {
        return FIRST_RETRY_MILLIS << Math.min(earlierFailures, MAX_RETRY_DOUBLINGS);
    }

    private static void release(Entry entry) {
        if (entry.frame != null) {
            memory -= entry.frame.decoded.memory();
            entry.frame.close();
            entry.frame = null;
        }
    }

    public static final class Frame {
        private final Decoded decoded;
        private final DynamicTexture texture;
        private final ResourceLocation location;
        private final long startedAt = Util.getMillis();
        private int shown;
        private boolean closed;

        private Frame(Decoded decoded) {
            this.decoded = decoded;
            texture = new DynamicTexture(decoded.frames().getFirst());
            location = Minecraft.getInstance().getTextureManager().register("betterui_chat", texture);
            texture.setFilter(true, false);
            // Smooth scaling would otherwise blend each edge with the opposite one.
            RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        }

        public int width() {
            return decoded.width();
        }

        public int height() {
            return decoded.height();
        }

        /** Draws the current animation frame; does nothing once the image has been evicted. */
        public void draw(GuiGraphics graphics, int x, int y, int width, int height, int alpha) {
            draw(graphics, x, y, width, height, 0, height, alpha);
        }

        /** Draws the same image, but only its rows {@code from} up to {@code to}. */
        void draw(GuiGraphics graphics, int x, int y, int width, int height, int from, int to, int alpha) {
            draw(graphics, alpha, () -> graphics.blit(location, x, y + from, width, to - from, 0, from, width, to - from, width, height));
        }

        /** Draws the same image, but cut to a circle. */
        void drawCircle(GuiGraphics graphics, int x, int y, int size, int alpha) {
            draw(graphics, alpha, () -> RoundAvatar.blit(graphics, location, x, y, size));
        }

        private void draw(GuiGraphics graphics, int alpha, Runnable shape) {
            if (closed) {
                return;
            }
            show(decoded.timing().currentFrameIndex(Util.getMillis() - startedAt));
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            graphics.setColor(1, 1, 1, alpha / 255F);
            shape.run();
            graphics.setColor(1, 1, 1, 1);
            RenderSystem.disableBlend();
        }

        private void show(int index) {
            if (index == shown) {
                return;
            }
            shown = index;
            texture.bind();
            decoded.frames().get(index).upload(0, 0, 0, false);
            // Uploading resets the filter to nearest.
            texture.setFilter(true, false);
        }

        private void close() {
            closed = true;
            Minecraft.getInstance().getTextureManager().release(location);
            decoded.close();
        }
    }
}
