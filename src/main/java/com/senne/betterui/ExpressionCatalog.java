package com.senne.betterui;

import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.function.Function;
import java.util.function.LongSupplier;
import net.minecraft.SharedConstants;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.event.Level;

/** The stickers and GIFs a player can send, fetched in the background while the render thread polls for them. */
final class ExpressionCatalog {
    static final Duration DEBOUNCE = Duration.ofMillis(300);
    static final Duration FIRST_RETRY = Duration.ofSeconds(2);
    static final Duration REJECTED_RETRY = Duration.ofMinutes(5);
    // A server that is still starting counts as loading until this many attempts failed.
    static final int MAX_ATTEMPTS = 3;
    static final int MAX_SEARCHES = 32;
    // The server refuses longer searches.
    static final int MAX_QUERY = 64;
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Duration TIMEOUT = Duration.ofSeconds(15);
    private static final ExpressionCatalog INSTANCE = new ExpressionCatalog(ExpressionCatalog::download,
            task -> Thread.ofVirtual().name("betterui-expressions").start(task), System::nanoTime);

    private final Source source;
    private final Executor executor;
    private final LongSupplier nanos;
    private final Map<String, Listing<Gif>> searches = new LinkedHashMap<>(16, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Listing<Gif>> eldest) {
            return size() > MAX_SEARCHES;
        }
    };
    private String base = "";
    @Nullable
    private Listing<Sticker> stickers;
    private String search = "";
    private long searchedAt;

    /** Loading, failed or, when neither is set, complete, as it is without a server. A failed result recovers while it is polled. */
    record Result<T>(List<T> items, boolean loading, boolean failed) {
        Result {
            items = List.copyOf(items);
        }
    }

    record Sticker(String id, String name, String format, String url) {
    }

    record Gif(String id, String title, String previewUrl, String url) {
    }

    interface Source {
        String get(URI uri) throws IOException, InterruptedException;
    }

    ExpressionCatalog(Source source, Executor executor, LongSupplier nanos) {
        this.source = source;
        this.executor = executor;
        this.nanos = nanos;
    }

    static Result<Sticker> stickers() {
        return INSTANCE.pollStickers();
    }

    /** The GIFs for a search, or the trending ones when it is blank. */
    static Result<Gif> gifs(String query) {
        return INSTANCE.pollGifs(query);
    }

    Result<Sticker> pollStickers() {
        if (!hasServer()) {
            return new Result<>(List.of(), false, false);
        }
        if (stickers == null) {
            stickers = new Listing<>("stickers", "", ExpressionCatalog::sticker);
        }
        return stickers.poll(true);
    }

    Result<Gif> pollGifs(String query) {
        if (!hasServer()) {
            return new Result<>(List.of(), false, false);
        }
        String wanted = searchText(query);
        if (!wanted.equals(search)) {
            Listing<Gif> previous = searches.get(search);
            if (previous != null) {
                previous.cancel();
            }
            search = wanted;
            searchedAt = nanos.getAsLong();
        }
        boolean settled = wanted.isEmpty() || nanos.getAsLong() - searchedAt >= DEBOUNCE.toNanos();
        Listing<Gif> listing = searches.get(wanted);
        if (listing == null) {
            if (!settled) {
                return new Result<>(List.of(), true, false);
            }
            listing = new Listing<>("gifs", "?limit=24&q=" + URLEncoder.encode(wanted, StandardCharsets.UTF_8), ExpressionCatalog::gif);
            searches.put(wanted, listing);
        }
        return listing.poll(settled);
    }

    // Another server starts empty, because the lists of the previous one do not apply to it.
    private boolean hasServer() {
        String configured = ChatConfig.apiBaseUrl();
        if (!configured.equals(base)) {
            if (stickers != null) {
                stickers.cancel();
                stickers = null;
            }
            searches.values().forEach(Listing::cancel);
            searches.clear();
            base = configured;
        }
        return !base.isEmpty();
    }

    private static String searchText(String query) {
        String text = query.strip();
        return text.codePointCount(0, text.length()) > MAX_QUERY
                ? text.substring(0, text.offsetByCodePoints(0, MAX_QUERY)).strip()
                : text;
    }

    private static String download(URI uri) throws IOException, InterruptedException {
        return EmoteCatalog.fetch(Http.CLIENT, EmoteCatalog.request(uri, TIMEOUT), TIMEOUT);
    }

    private static <T> List<T> parse(String json, Function<JsonElement, T> reader) {
        JsonElement root = JsonParser.parseString(json);
        if (!root.isJsonArray()) {
            throw new JsonParseException("Expected a list");
        }
        List<T> items = new ArrayList<>();
        for (JsonElement entry : root.getAsJsonArray()) {
            T item = reader.apply(entry);
            if (item != null) {
                items.add(item);
            }
        }
        return items;
    }

    @Nullable
    private static Sticker sticker(JsonElement entry) {
        String id = EmoteCatalog.string(entry, "id");
        String name = EmoteCatalog.string(entry, "name");
        String format = EmoteCatalog.string(entry, "format");
        String url = EmoteCatalog.string(entry, "url");
        return id != null && name != null && format != null && sendable(url) ? new Sticker(id, name, format, url) : null;
    }

    @Nullable
    private static Gif gif(JsonElement entry) {
        String id = EmoteCatalog.string(entry, "id");
        String title = EmoteCatalog.string(entry, "title");
        String previewUrl = EmoteCatalog.string(entry, "previewUrl");
        String url = EmoteCatalog.string(entry, "url");
        return id != null && title != null && ChatUrls.media(previewUrl) && sendable(url)
                ? new Gif(id, title, previewUrl, url)
                : null;
    }

    private static boolean sendable(@Nullable String url) {
        return ChatUrls.image(url) && url.length() <= SharedConstants.MAX_CHAT_LENGTH;
    }

    private final class Listing<T> {
        private final String name;
        private final String url;
        private final Function<JsonElement, T> reader;
        private Result<T> result = new Result<>(List.of(), true, false);
        @Nullable
        private FutureTask<List<T>> request;
        private int failures;
        private long retryAt;

        Listing(String name, String parameters, Function<JsonElement, T> reader) {
            this.name = name;
            this.url = base + ChatConfig.API_PATH + name + parameters;
            this.reader = reader;
        }

        Result<T> poll(boolean mayStart) {
            if (request != null && request.isDone()) {
                finish(request);
                request = null;
            }
            boolean complete = !result.loading() && !result.failed();
            if (mayStart && !complete && request == null && (failures == 0 || nanos.getAsLong() - retryAt >= 0)) {
                // Resolved in the task, so that a malformed apiBaseUrl fails the listing and not the render thread.
                request = new FutureTask<>(() -> parse(source.get(URI.create(url)), reader));
                executor.execute(request);
            }
            return result;
        }

        // A finished request is kept, because its answer still belongs to this listing.
        void cancel() {
            if (request != null && request.cancel(true)) {
                request = null;
            }
        }

        private void finish(FutureTask<List<T>> done) {
            if (done.state() == FutureTask.State.SUCCESS) {
                result = new Result<>(done.resultNow(), false, false);
                return;
            }
            Throwable cause = done.exceptionNow();
            boolean busy = cause instanceof IOException && !(cause instanceof EmoteCatalog.RejectedException);
            Duration delay = busy ? EmoteCatalog.retryDelay(FIRST_RETRY, failures) : REJECTED_RETRY;
            failures++;
            retryAt = nanos.getAsLong() + delay.toNanos();
            boolean failed = result.failed() || !busy || failures >= MAX_ATTEMPTS;
            result = new Result<>(List.of(), !failed, failed);
            LOGGER.atLevel(failures == 1 ? Level.WARN : Level.DEBUG)
                    .log("Could not load the {}, retrying in {}s: {}", name, delay.toSeconds(), cause.toString());
        }
    }

    // Created on first use, which is on a background thread because building a client is slow.
    private static final class Http {
        static final HttpClient CLIENT = EmoteCatalog.client(TIMEOUT);
    }
}
