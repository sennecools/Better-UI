package com.senne.betterui;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.event.Level;

@EventBusSubscriber(modid = "betterui", value = Dist.CLIENT)
public final class EmoteCatalog {
    static final int MAX_BYTES = 1 << 20;
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Duration TIMEOUT = Duration.ofSeconds(15);
    private static final Duration FIRST_RETRY = Duration.ofSeconds(5);
    private static final Duration MAX_RETRY = Duration.ofMinutes(5);
    private static final Pattern NAME = Pattern.compile("\\w{2,32}");
    private static volatile Map<String, String> emotes = Map.of();
    @Nullable
    private static Thread refresher;
    private static String refreshed = "";

    private EmoteCatalog() {
    }

    @Nullable
    public static String url(String name) {
        return emotes.get(name);
    }

    public static List<String> names() {
        return List.copyOf(emotes.keySet());
    }

    static List<String> urls() {
        return List.copyOf(emotes.values());
    }

    @SubscribeEvent
    static void onClientSetup(FMLClientSetupEvent event) {
        refreshWhile(ChatConfig.discordEmotes());
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        refreshWhile(ChatConfig.discordEmotes());
    }

    // The list is fetched once per source, but a fetch that was cut off starts over when the emotes return.
    private static void refreshWhile(boolean enabled) {
        String source = ChatConfig.emotesUrl();
        if (refresher != null && !source.equals(refreshed)) {
            forget(refresher);
            refresher = null;
        }
        if (enabled && refresher == null) {
            refreshed = source;
            refresher = source.isBlank() ? null : startRefresh(source);
        } else if (!enabled && refresher != null && refresher.isAlive()) {
            refresher.interrupt();
            refresher = null;
        }
    }

    // Both hold the lock, so a refresh that was stopped cannot bring back the emotes of the previous server.
    private static synchronized void forget(Thread refresh) {
        refresh.interrupt();
        emotes = Map.of();
    }

    private static synchronized void publish(Map<String, String> parsed) {
        if (!Thread.currentThread().isInterrupted()) {
            emotes = parsed;
        }
    }

    private static Thread startRefresh(String source) {
        Path cache = cacheFile(FMLPaths.GAMEDIR.get().resolve("betterui"), source);
        return Thread.ofVirtual().name("betterui-emotes").start(() -> {
            try {
                refresh(source, cache, TIMEOUT, FIRST_RETRY);
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            }
        });
    }

    // One file per source, so that the emotes of one server are never shown for another.
    static Path cacheFile(Path directory, String source) {
        return directory.resolve("emotes-" + UUID.nameUUIDFromBytes(source.getBytes(StandardCharsets.UTF_8)) + ".json");
    }

    static void refresh(String source, Path cache, Duration timeout, Duration firstRetry) throws InterruptedException {
        readCache(cache);
        HttpRequest request;
        try {
            request = request(URI.create(source), timeout);
        } catch (IllegalArgumentException invalid) {
            LOGGER.warn("The configured apiBaseUrl or emotesUrl is not a valid HTTP URL: {}", invalid.getMessage());
            return;
        }
        HttpClient client = client(timeout);
        for (int failures = 0; ; failures++) {
            try {
                String json = fetch(client, request, timeout);
                publish(parse(json));
                writeCache(cache, json);
                return;
            } catch (RejectedException | JsonParseException permanent) {
                LOGGER.warn("Could not use the emote list, keeping {} cached emotes: {}", emotes.size(), permanent.toString());
                return;
            } catch (IOException transientFailure) {
                Duration delay = retryDelay(firstRetry, failures);
                LOGGER.atLevel(failures == 0 ? Level.WARN : Level.DEBUG)
                        .log("Could not fetch the emote list, retrying in {}s: {}", delay.toSeconds(), transientFailure.toString());
                Thread.sleep(delay);
            }
        }
    }

    static HttpClient client(Duration timeout) {
        return HttpClient.newBuilder()
                .connectTimeout(timeout)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    static HttpRequest request(URI uri, Duration timeout) {
        return HttpRequest.newBuilder(uri).timeout(timeout).header("Accept", "application/json").build();
    }

    // The request timeout stops at the headers; this deadline also covers a stalled body.
    static String fetch(HttpClient client, HttpRequest request, Duration timeout) throws IOException, InterruptedException {
        CompletableFuture<HttpResponse<byte[]>> pending = client.sendAsync(request, info -> info.statusCode() == 200
                ? new BoundedBody()
                : HttpResponse.BodySubscribers.replacing(new byte[0]));
        try {
            HttpResponse<byte[]> response = pending.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
            int status = response.statusCode();
            if (status == 200) {
                return new String(response.body(), StandardCharsets.UTF_8);
            }
            throw status == 429 ? new RateLimitedException()
                    : isTransient(status) ? new IOException(answered(status)) : new RejectedException(status);
        } catch (TimeoutException stalled) {
            throw new IOException("No complete response within " + timeout.toSeconds() + "s", stalled);
        } catch (ExecutionException failed) {
            if (failed.getCause() instanceof IOException cause) {
                throw cause;
            }
            throw new IllegalStateException("Unexpected request failure", failed.getCause());
        } finally {
            pending.cancel(true);
        }
    }

    private static String answered(int status) {
        return "The server answered with HTTP " + status;
    }

    static boolean isTransient(int status) {
        return status == 408 || status == 425 || status == 429 || status >= 500;
    }

    static Duration retryDelay(Duration first, int failures) {
        Duration delay = first.multipliedBy(1L << Math.min(failures, 16));
        return delay.compareTo(MAX_RETRY) > 0 ? MAX_RETRY : delay;
    }

    static Map<String, String> parse(String json) {
        JsonElement root = JsonParser.parseString(json);
        JsonElement list = root.isJsonObject() ? root.getAsJsonObject().get("emotes") : root;
        if (list == null || !list.isJsonArray()) {
            throw new JsonParseException("Expected a list of emotes");
        }
        Map<String, String> parsed = new LinkedHashMap<>();
        for (JsonElement entry : list.getAsJsonArray()) {
            String name = string(entry, "name");
            String url = string(entry, "url");
            if (name != null && url != null && NAME.matcher(name).matches() && ChatUrls.emote(url)) {
                parsed.putIfAbsent(name, url);
            }
        }
        return Collections.unmodifiableMap(parsed);
    }

    @Nullable
    static String string(JsonElement entry, String key) {
        JsonElement value = entry instanceof JsonObject object ? object.get(key) : null;
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString() ? value.getAsString() : null;
    }

    private static void readCache(Path cache) {
        if (Files.notExists(cache)) {
            return;
        }
        try {
            publish(parse(Files.readString(cache)));
        } catch (IOException | JsonParseException invalid) {
            LOGGER.warn("Could not read the cached emote list {}", cache, invalid);
        }
    }

    private static void writeCache(Path cache, String json) {
        try {
            Files.createDirectories(cache.getParent());
            Path partial = cache.resolveSibling(cache.getFileName() + ".tmp");
            Files.writeString(partial, json);
            Files.move(partial, cache, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException failed) {
            LOGGER.warn("Could not cache the emote list in {}", cache, failed);
        }
    }

    static final class RateLimitedException extends IOException {
        RateLimitedException() {
            super(answered(429));
        }
    }

    static final class RejectedException extends IOException {
        private final int status;

        RejectedException(int status) {
            super(answered(status));
            this.status = status;
        }

        RejectedException(String message) {
            super(message);
            this.status = 0;
        }

        /** The HTTP status, or 0 when something else in the answer was refused. */
        int status() {
            return status;
        }
    }

    private static final class BoundedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final HttpResponse.BodySubscriber<byte[]> body = HttpResponse.BodySubscribers.ofByteArray();
        private Flow.Subscription subscription;
        private long received;

        @Override
        public CompletionStage<byte[]> getBody() {
            return body.getBody();
        }

        @Override
        public void onSubscribe(Flow.Subscription subscription) {
            this.subscription = subscription;
            body.onSubscribe(subscription);
        }

        @Override
        public void onNext(List<ByteBuffer> buffers) {
            for (ByteBuffer buffer : buffers) {
                received += buffer.remaining();
            }
            if (received > MAX_BYTES) {
                subscription.cancel();
                body.onError(new RejectedException("The emote list is larger than " + MAX_BYTES + " bytes"));
            } else {
                body.onNext(buffers);
            }
        }

        @Override
        public void onError(Throwable failure) {
            body.onError(failure);
        }

        @Override
        public void onComplete() {
            body.onComplete();
        }
    }
}
