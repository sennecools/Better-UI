package com.senne.betterui;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.UnaryOperator;
import net.minecraft.Util;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLPaths;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

/** Remembers how often emoji and stickers are used and which GIFs are favorites; only the IO pool touches the disk after setup. */
@EventBusSubscriber(modid = "betterui", value = Dist.CLIENT)
public final class ExpressionFavorites {
    static final int MAX_FREQUENT = 12;
    static final int MAX_NAMES = 256;
    static final int MAX_GIFS = 256;
    static final int MAX_FILE_BYTES = 4 << 20;
    private static final int MAX_NAME_LENGTH = 64;
    private static final int MAX_ID_LENGTH = 128;
    private static final int MAX_TITLE_LENGTH = 256;
    private static final int MAX_SENT_URL_LENGTH = 256;
    private static final String FILE_NAME = "betterui-favorites.json";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static volatile Store store = Store.inMemory();

    private ExpressionFavorites() {
    }

    @SubscribeEvent
    static void onClientSetup(FMLClientSetupEvent event) {
        // Minecraft finishes queued IO pool tasks before it exits, so the last change is saved too.
        store = Store.open(FMLPaths.CONFIGDIR.get().resolve(FILE_NAME), Util.ioPool());
    }

    static void useEmoji(String name) {
        store.useEmoji(name);
    }

    static void useSticker(String id) {
        store.useSticker(id);
    }

    static List<String> frequentEmoji() {
        return store.state().emoji().frequent();
    }

    static List<String> frequentStickers() {
        return store.state().stickers().frequent();
    }

    /** The favorite GIFs, newest first. */
    static List<ExpressionCatalog.Gif> gifs() {
        return store.state().gifs();
    }

    static boolean isFavorite(String id) {
        return store.state().isFavorite(id);
    }

    static void toggle(ExpressionCatalog.Gif gif) {
        store.toggle(gif);
    }

    static State parse(String json) {
        JsonElement root = JsonParser.parseString(json);
        if (!root.isJsonObject()) {
            throw new JsonParseException("Expected a JSON object");
        }
        JsonObject object = root.getAsJsonObject();
        return new State(parseUsage(object.get("emoji")), parseUsage(object.get("stickers")), parseGifs(object.get("gifs")));
    }

    static String toJson(State state) {
        JsonObject root = new JsonObject();
        root.add("emoji", usageJson(state.emoji()));
        root.add("stickers", usageJson(state.stickers()));
        JsonArray gifs = new JsonArray();
        for (ExpressionCatalog.Gif gif : state.gifs()) {
            JsonObject entry = new JsonObject();
            entry.addProperty("id", gif.id());
            entry.addProperty("title", gif.title());
            entry.addProperty("previewUrl", gif.previewUrl());
            entry.addProperty("url", gif.url());
            gifs.add(entry);
        }
        root.add("gifs", gifs);
        return new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(root) + "\n";
    }

    private static Usage parseUsage(@Nullable JsonElement section) {
        if (section == null) {
            return Usage.NONE;
        }
        if (!section.isJsonObject()) {
            throw new JsonParseException("Expected use counts by name");
        }
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> entry : section.getAsJsonObject().entrySet()) {
            int count = count(entry.getValue());
            if (counts.size() < MAX_NAMES && count > 0 && validText(entry.getKey(), MAX_NAME_LENGTH)) {
                counts.put(entry.getKey(), count);
            }
        }
        return Usage.of(counts);
    }

    private static List<ExpressionCatalog.Gif> parseGifs(@Nullable JsonElement section) {
        if (section == null) {
            return List.of();
        }
        if (!section.isJsonArray()) {
            throw new JsonParseException("Expected a list of GIFs");
        }
        Map<String, ExpressionCatalog.Gif> gifs = new LinkedHashMap<>();
        for (JsonElement entry : section.getAsJsonArray()) {
            ExpressionCatalog.Gif gif = storable(string(entry, "id"), string(entry, "title"), string(entry, "previewUrl"), string(entry, "url"));
            if (gif != null && gifs.size() < MAX_GIFS) {
                gifs.putIfAbsent(gif.id(), gif);
            }
        }
        return List.copyOf(gifs.values());
    }

    private static JsonObject usageJson(Usage usage) {
        JsonObject counts = new JsonObject();
        usage.counts().forEach(counts::addProperty);
        return counts;
    }

    /** The GIF as it is kept on disk, or null when it may not be downloaded or sent. */
    @Nullable
    private static ExpressionCatalog.Gif storable(@Nullable String id, @Nullable String title, @Nullable String previewUrl, @Nullable String url) {
        if (!validText(id, MAX_ID_LENGTH) || !ChatUrls.media(previewUrl) || !ChatUrls.image(url) || url.length() > MAX_SENT_URL_LENGTH) {
            return null;
        }
        return new ExpressionCatalog.Gif(id, title == null ? "" : clip(title), previewUrl, url);
    }

    private static String clip(String title) {
        if (title.length() <= MAX_TITLE_LENGTH) {
            return title;
        }
        boolean splitsPair = Character.isHighSurrogate(title.charAt(MAX_TITLE_LENGTH - 1));
        return title.substring(0, splitsPair ? MAX_TITLE_LENGTH - 1 : MAX_TITLE_LENGTH);
    }

    private static boolean validText(@Nullable String text, int maxLength) {
        return text != null && !text.isBlank() && text.length() <= maxLength && text.chars().noneMatch(Character::isISOControl);
    }

    @Nullable
    private static String string(JsonElement entry, String key) {
        JsonElement value = entry instanceof JsonObject object ? object.get(key) : null;
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString() ? value.getAsString() : null;
    }

    private static int count(JsonElement value) {
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
            return 0;
        }
        try {
            return Integer.parseInt(value.getAsString());
        } catch (NumberFormatException outOfRange) {
            return 0;
        }
    }

    /** Use counts from least to most recently used, and the same names from most to least frequent. */
    record Usage(Map<String, Integer> counts, List<String> ranked) {
        static final Usage NONE = new Usage(Map.of(), List.of());

        static Usage of(Map<String, Integer> counts) {
            List<String> ranked = new ArrayList<>(counts.keySet());
            Collections.reverse(ranked);
            ranked.sort(Comparator.comparing((String name) -> counts.get(name)).reversed());
            return new Usage(Collections.unmodifiableMap(counts), List.copyOf(ranked));
        }

        Usage used(String name) {
            Map<String, Integer> next = new LinkedHashMap<>(counts);
            Integer before = next.remove(name);
            if (next.size() >= MAX_NAMES) {
                next.remove(ranked.getLast());
            }
            next.put(name, before == null ? 1 : Math.max(before, before + 1));
            return of(next);
        }

        List<String> frequent() {
            return ranked.subList(0, Math.min(MAX_FREQUENT, ranked.size()));
        }
    }

    record State(Usage emoji, Usage stickers, List<ExpressionCatalog.Gif> gifs) {
        static final State EMPTY = new State(Usage.NONE, Usage.NONE, List.of());

        boolean isFavorite(String id) {
            for (ExpressionCatalog.Gif gif : gifs) {
                if (gif.id().equals(id)) {
                    return true;
                }
            }
            return false;
        }

        State toggled(ExpressionCatalog.Gif gif) {
            List<ExpressionCatalog.Gif> next = new ArrayList<>(gifs);
            if (!next.removeIf(favorite -> favorite.id().equals(gif.id()))) {
                next.addFirst(gif);
            }
            return new State(emoji, stickers, List.copyOf(next.subList(0, Math.min(MAX_GIFS, next.size()))));
        }
    }

    static final class Store {
        private final AtomicReference<State> state;
        private final AtomicBoolean saveQueued = new AtomicBoolean();
        @Nullable
        private final Path file;
        private final Executor writer;

        private Store(State initial, @Nullable Path file, Executor writer) {
            this.state = new AtomicReference<>(initial);
            this.file = file;
            this.writer = writer;
        }

        static Store inMemory() {
            return new Store(State.EMPTY, null, discarded -> { });
        }

        static Store open(Path file, Executor writer) {
            try {
                return new Store(Files.notExists(file) ? State.EMPTY : parse(read(file)), file, writer);
            } catch (JsonParseException invalid) {
                return replaceInvalid(file, writer, invalid);
            } catch (IOException unreadable) {
                LOGGER.warn("Could not read {}, favorites will not be saved this session", file, unreadable);
                return inMemory();
            }
        }

        State state() {
            return state.get();
        }

        void useEmoji(String name) {
            if (validText(name, MAX_NAME_LENGTH)) {
                update(old -> new State(old.emoji().used(name), old.stickers(), old.gifs()));
            } else {
                LOGGER.warn("Not counting an emoji with an unusable name");
            }
        }

        void useSticker(String id) {
            if (validText(id, MAX_NAME_LENGTH)) {
                update(old -> new State(old.emoji(), old.stickers().used(id), old.gifs()));
            } else {
                LOGGER.warn("Not counting a sticker with an unusable id");
            }
        }

        void toggle(ExpressionCatalog.Gif gif) {
            ExpressionCatalog.Gif stored = storable(gif.id(), gif.title(), gif.previewUrl(), gif.url());
            if (stored == null) {
                LOGGER.warn("Not changing the favorite GIF {}, its id or URLs are not allowed", gif.id());
                return;
            }
            update(old -> old.toggled(stored));
        }

        private void update(UnaryOperator<State> change) {
            state.updateAndGet(change);
            if (saveQueued.compareAndSet(false, true)) {
                writer.execute(this::save);
            }
        }

        private synchronized void save() {
            // Cleared before reading the state, so a change made during the write queues another save.
            saveQueued.set(false);
            try {
                Files.createDirectories(file.getParent());
                Path partial = file.resolveSibling(file.getFileName() + ".tmp");
                Files.write(partial, toJson(state.get()).getBytes(StandardCharsets.UTF_8));
                Files.move(partial, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException failed) {
                LOGGER.warn("Could not save the favorites in {}", file, failed);
            }
        }

        private static Store replaceInvalid(Path file, Executor writer, JsonParseException invalid) {
            Path backup = file.resolveSibling(file.getFileName() + ".invalid");
            try {
                Files.move(file, backup, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException failed) {
                failed.addSuppressed(invalid);
                LOGGER.warn("Could not set the invalid {} aside, favorites will not be saved this session", file, failed);
                return inMemory();
            }
            LOGGER.warn("Starting with empty favorites, the invalid file was moved to {}", backup, invalid);
            return new Store(State.EMPTY, file, writer);
        }

        private static String read(Path file) throws IOException {
            try (InputStream in = Files.newInputStream(file)) {
                byte[] bytes = in.readNBytes(MAX_FILE_BYTES + 1);
                if (bytes.length > MAX_FILE_BYTES) {
                    throw new JsonParseException("Larger than " + MAX_FILE_BYTES + " bytes");
                }
                return new String(bytes, StandardCharsets.UTF_8);
            }
        }
    }
}
