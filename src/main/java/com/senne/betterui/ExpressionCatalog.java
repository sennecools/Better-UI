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
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.function.Function;
import java.util.function.LongSupplier;
import net.minecraft.SharedConstants;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.event.Level;

/** The stickers and GIFs a player can send, fetched in the background while the render thread polls for them. */
@EventBusSubscriber(modid = "betterui", value = Dist.CLIENT)
final class ExpressionCatalog {
    static final Duration DEBOUNCE = Duration.ofMillis(300);
    // The GIFs are polled every frame while they are shown, so a longer pause means that they were not.
    static final Duration AWAY = Duration.ofSeconds(1);
    static final Duration FIRST_RETRY = Duration.ofSeconds(2);
    static final Duration REJECTED_RETRY = Duration.ofMinutes(5);
    // All players share the searches that Klipy allows in an hour, so asking again soon only takes from the others.
    static final Duration LIMITED_RETRY = Duration.ofMinutes(5);
    // A server that is still starting counts as loading until this many attempts failed.
    static final int MAX_ATTEMPTS = 3;
    static final int MAX_SEARCHES = 32;
    // Shared by all searches; the one that is shown may grow beyond it.
    static final int MAX_CACHED_GIFS = 2000;
    // The server refuses longer searches.
    static final int MAX_QUERY = 64;
    // Klipy's address only varies by the key, so not finding it means that the key is unknown.
    private static final Set<Integer> KEY_REJECTED = Set.of(401, 403, 404);
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Duration TIMEOUT = Duration.ofSeconds(15);
    private static final ExpressionCatalog INSTANCE = new ExpressionCatalog(ExpressionCatalog::download,
            task -> Thread.ofVirtual().name("betterui-expressions").start(task), System::nanoTime);

    private final Source source;
    private final Executor executor;
    private final LongSupplier nanos;
    private final Map<String, Search> searches = new LinkedHashMap<>(16, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Search> eldest) {
            return size() > MAX_SEARCHES;
        }
    };
    // Kept when the server changes, because Klipy is the same for all of them.
    private final Backoff klipy = new Backoff();
    private String base = "";
    private AppKey appKey = new AppKey();
    @Nullable
    private Listing<Sticker> stickers;
    private String search = "";
    private long searchedAt;
    private long polledAt;

    /** What has loaded from Klipy or the server, and whether more is loading, failed or held back by Klipy's search limit. */
    record Result<T>(List<T> items, boolean loading, boolean failed, boolean limited, boolean klipy) {
        Result {
            items = List.copyOf(items);
        }

        Result(List<T> items, boolean loading, boolean failed) {
            this(items, loading, failed, false, false);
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

    /** Loads the next page of the search that {@link #gifs} shows, unless it is loading already or there are no more. */
    static void moreGifs(String query) {
        INSTANCE.pollMoreGifs(query);
    }

    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        INSTANCE.renewKey();
    }

    Result<Sticker> pollStickers() {
        if (!hasServer()) {
            return new Result<>(List.of(), false, false);
        }
        if (stickers == null) {
            stickers = new BotListing<>("stickers", "", ExpressionCatalog::sticker);
        }
        return stickers.poll(true);
    }

    Result<Gif> pollGifs(String query) {
        if (!hasServer()) {
            return new Result<>(List.of(), false, false);
        }
        String wanted = searchText(query);
        long now = nanos.getAsLong();
        boolean returned = now - polledAt > AWAY.toNanos();
        polledAt = now;
        if (!wanted.equals(search)) {
            Search previous = searches.get(search);
            if (previous != null) {
                previous.leave();
            }
            search = wanted;
            searchedAt = now;
            returned = true;
        }
        appKey.poll();
        searches.values().forEach(left -> left.fromKlipy.collect());
        Search current = searches.get(wanted);
        if (current == null) {
            if (!settled() || appKey.pending()) {
                return new Result<>(List.of(), true, false, limited(), appKey.value != null && klipy.ready());
            }
            current = new Search(wanted);
            searches.put(wanted, current);
        }
        Result<Gif> result = current.poll(returned, settled());
        trim();
        return result;
    }

    void pollMoreGifs(String query) {
        if (!hasServer() || !searchText(query).equals(search)) {
            return;
        }
        Search current = searches.get(search);
        if (current != null) {
            current.more();
            current.poll(false, settled());
        }
    }

    private boolean settled() {
        return search.isEmpty() || nanos.getAsLong() - searchedAt >= DEBOUNCE.toNanos();
    }

    private boolean limited() {
        return appKey.value != null && klipy.coolingDown();
    }

    // The search that is shown was used last, so it is never the one to go.
    private void trim() {
        int cached = searches.values().stream().mapToInt(Search::size).sum();
        Iterator<Search> eldest = searches.values().iterator();
        while (cached > MAX_CACHED_GIFS && searches.size() > 1) {
            cached -= eldest.next().size();
            eldest.remove();
        }
    }

    // Another server starts empty, because the lists of the previous one do not apply to it.
    private boolean hasServer() {
        String configured = ChatConfig.apiBaseUrl();
        if (!configured.equals(base)) {
            forget();
            base = configured;
            appKey = new AppKey();
        }
        return !base.isEmpty();
    }

    // The lists still apply when the player joins the same server again, but its bot may have got another key.
    void renewKey() {
        searches.values().forEach(Search::cancel);
        appKey.cancel();
        appKey = new AppKey();
    }

    private void forget() {
        if (stickers != null) {
            stickers.cancel();
            stickers = null;
        }
        searches.values().forEach(Search::cancel);
        searches.clear();
        appKey.cancel();
        base = "";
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

    private static boolean busy(Throwable cause) {
        return cause instanceof IOException && !(cause instanceof EmoteCatalog.RejectedException);
    }

    // Other messages can quote the address, which has the Klipy key in it, or the answer.
    private static String reason(Throwable cause) {
        return cause instanceof EmoteCatalog.RejectedException ? cause.getMessage() : cause.getClass().getSimpleName();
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

    private record Page<T>(List<T> items, boolean hasNext) {
    }

    private final class Backoff {
        private int failures;
        private long retryAt;
        private boolean limited;

        boolean ready() {
            return failures == 0 || nanos.getAsLong() - retryAt >= 0;
        }

        // An answer to an older request does not end the pause after too many of them.
        boolean coolingDown() {
            return limited && !ready();
        }

        Duration failed(Throwable cause) {
            if (coolingDown()) {
                return Duration.ofNanos(retryAt - nanos.getAsLong());
            }
            limited = false;
            return pause(busy(cause) ? EmoteCatalog.retryDelay(FIRST_RETRY, failures) : REJECTED_RETRY);
        }

        Duration limit() {
            limited = true;
            return pause(LIMITED_RETRY);
        }

        private Duration pause(Duration delay) {
            failures++;
            retryAt = nanos.getAsLong() + delay.toNanos();
            return delay;
        }

        void succeeded() {
            if (!coolingDown()) {
                failures = 0;
                limited = false;
            }
        }
    }

    /** The key with which this client may search Klipy, which the server is asked for once. It stays in memory only. */
    private final class AppKey {
        private final String url = base + ChatConfig.API_PATH + "gifs/source";
        private final Backoff backoff = new Backoff();
        @Nullable
        private FutureTask<String> request;
        private boolean known;
        @Nullable
        private String value;

        void poll() {
            if (!known && request == null && backoff.ready()) {
                request = new FutureTask<>(() -> Klipy.appKey(source.get(URI.create(url))));
                executor.execute(request);
            }
            if (request != null && request.isDone()) {
                finish(request);
                request = null;
            }
        }

        // Only the first attempt is worth waiting for, since the server has GIFs of its own.
        boolean pending() {
            return request != null && backoff.failures == 0;
        }

        boolean absent() {
            return known && value == null;
        }

        Duration reject(Throwable cause) {
            known = false;
            value = null;
            return backoff.failed(cause);
        }

        void cancel() {
            if (request != null) {
                request.cancel(true);
                request = null;
            }
        }

        private void finish(FutureTask<String> done) {
            if (done.state() == FutureTask.State.SUCCESS) {
                known = true;
                value = done.resultNow();
                backoff.succeeded();
                return;
            }
            Throwable cause = done.exceptionNow();
            known = !busy(cause);
            if (!known) {
                backoff.failed(cause);
            }
            LOGGER.debug("Using the GIFs of the server, because it did not name a provider: {}", reason(cause));
        }
    }

    /** The GIFs for one text: those of Klipy, or all of the server's own while Klipy cannot be used, but never both. */
    private final class Search {
        private final KlipyListing fromKlipy;
        private final Listing<Gif> fromBot;
        private boolean fallback;

        Search(String text) {
            fromKlipy = new KlipyListing(text);
            fromBot = new BotListing<>("gifs", "?limit=24&q=" + URLEncoder.encode(text, StandardCharsets.UTF_8), ExpressionCatalog::gif);
        }

        Result<Gif> poll(boolean returned, boolean mayStart) {
            // GIFs that the player is looking at are not replaced.
            if (returned || fromBot.items.isEmpty()) {
                fallback = false;
            }
            if (!fallback) {
                Result<Gif> result = fromKlipy.poll(mayStart);
                fallback = fromKlipy.unavailable();
                if (!fallback) {
                    return result;
                }
            }
            Result<Gif> result = fromBot.poll(mayStart);
            return new Result<>(result.items(), result.loading(), result.failed(), limited(), false);
        }

        void more() {
            (fallback ? fromBot : fromKlipy).more();
        }

        // Klipy has counted its request already, so that answer is kept for when the player returns.
        void leave() {
            fromBot.cancel();
        }

        void cancel() {
            fromKlipy.cancel();
            fromBot.cancel();
        }

        int size() {
            return fromKlipy.items.size() + fromBot.items.size();
        }
    }

    private abstract class Listing<T> {
        final Backoff backoff = new Backoff();
        private final String name;
        List<T> items = List.of();
        // Whether the next page is needed, which the first one always is.
        boolean wanted = true;
        @Nullable
        FutureTask<Page<T>> request;
        private int pages;
        private boolean hasNext = true;
        private int attempts;
        private boolean failed;

        Listing(String name) {
            this.name = name;
        }

        // Addresses are resolved in the task, so that a malformed one fails the listing and not the render thread.
        abstract Callable<Page<T>> load(int page);

        abstract Result<T> result(boolean loading, boolean failed);

        boolean ready() {
            return backoff.ready();
        }

        Duration backOff(Throwable cause) {
            return backoff.failed(cause);
        }

        void succeeded() {
            backoff.succeeded();
        }

        void collect() {
            if (request != null && request.isDone()) {
                finish(request);
                request = null;
            }
        }

        Result<T> poll(boolean mayStart) {
            collect();
            if (mayStart && wanted && request == null && ready()) {
                request = new FutureTask<>(load(pages + 1));
                executor.execute(request);
            }
            return result(wanted && !failed, wanted && failed);
        }

        void more() {
            wanted |= hasNext;
        }

        // The answer of a finished request still counts.
        void cancel() {
            if (request != null && !request.cancel(true)) {
                finish(request);
            }
            request = null;
        }

        private void finish(FutureTask<Page<T>> done) {
            if (done.state() == FutureTask.State.SUCCESS) {
                add(done.resultNow());
                return;
            }
            Throwable cause = done.exceptionNow();
            Duration delay = backOff(cause);
            attempts++;
            failed |= !busy(cause) || attempts >= MAX_ATTEMPTS;
            LOGGER.atLevel(attempts == 1 ? Level.WARN : Level.DEBUG)
                    .log("Could not load the {}, retrying in {}s: {}", name, delay.toSeconds(), reason(cause));
        }

        private void add(Page<T> page) {
            List<T> all = new ArrayList<>(items);
            all.addAll(page.items());
            items = List.copyOf(all);
            pages++;
            hasNext = page.hasNext() && !page.items().isEmpty();
            wanted = false;
            attempts = 0;
            failed = false;
            succeeded();
        }
    }

    private final class BotListing<T> extends Listing<T> {
        private final String url;
        private final Function<JsonElement, T> reader;

        BotListing(String name, String parameters, Function<JsonElement, T> reader) {
            super(name);
            this.url = base + ChatConfig.API_PATH + name + parameters;
            this.reader = reader;
        }

        @Override
        Callable<Page<T>> load(int page) {
            return () -> new Page<>(parse(source.get(URI.create(url)), reader), false);
        }

        @Override
        Result<T> result(boolean loading, boolean failed) {
            return new Result<>(items, loading, failed);
        }
    }

    private final class KlipyListing extends Listing<Gif> {
        private final String text;

        KlipyListing(String text) {
            super("KLIPY GIFs");
            this.text = text;
        }

        @Override
        Callable<Page<Gif>> load(int page) {
            String key = appKey.value;
            return () -> {
                Klipy.Page found = Klipy.page(source.get(Klipy.uri(key, text, page)));
                return new Page<>(found.gifs(), found.hasNext());
            };
        }

        @Override
        Result<Gif> result(boolean loading, boolean failed) {
            boolean limited = wanted && request == null && limited();
            // Without any GIFs a failure is never shown, since those of the server take over.
            boolean retrying = failed && items.isEmpty();
            return new Result<>(items, (loading || retrying) && !limited, failed && !retrying && !limited, limited, true);
        }

        @Override
        boolean ready() {
            return appKey.value != null && klipy.ready() && super.ready();
        }

        // A busy Klipy is busy for every search, but a refused one says nothing about the others.
        @Override
        Duration backOff(Throwable cause) {
            if (busy(cause)) {
                return cause instanceof EmoteCatalog.RateLimitedException ? klipy.limit() : klipy.failed(cause);
            }
            klipy.succeeded();
            return cause instanceof EmoteCatalog.RejectedException rejected && KEY_REJECTED.contains(rejected.status())
                    ? appKey.reject(cause)
                    : super.backOff(cause);
        }

        @Override
        void succeeded() {
            super.succeeded();
            klipy.succeeded();
        }

        boolean unavailable() {
            return appKey.absent() || wanted && request == null && items.isEmpty() && !ready();
        }
    }

    // Created on first use, which is on a background thread because building a client is slow.
    private static final class Http {
        static final HttpClient CLIENT = EmoteCatalog.client(TIMEOUT);
    }
}
