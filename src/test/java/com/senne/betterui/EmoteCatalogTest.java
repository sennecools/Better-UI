package com.senne.betterui;

import com.google.gson.JsonParseException;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.lang.reflect.Field;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(20)
class EmoteCatalogTest {
    private static final String WAVE_URL = "https://cdn.discordapp.com/emojis/123456789012345678.png";
    private static final String DANCE_URL = "https://cdn.discordapp.com/emojis/223456789012345678.gif";
    private static final String WAVE = entry("123456789012345678", "wave", false, WAVE_URL);
    private static final String DANCE = entry("223456789012345678", "Dance_1", true, DANCE_URL);

    @TempDir
    Path directory;
    private final AtomicInteger requests = new AtomicInteger();
    private HttpServer server;
    private Path cache;

    @BeforeEach
    void startServer() throws IOException {
        cache = directory.resolve("betterui").resolve("emotes.json");
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void parsesTheTopLevelListInOrder() {
        Map<String, String> emotes = EmoteCatalog.parse("[" + WAVE + "," + DANCE + "]");
        assertEquals(List.of("wave", "Dance_1"), List.copyOf(emotes.keySet()));
        assertEquals(WAVE_URL, emotes.get("wave"));
        assertEquals(DANCE_URL, emotes.get("Dance_1"));
    }

    @Test
    void parsesTheWrappedList() {
        assertEquals(Map.of("wave", WAVE_URL), EmoteCatalog.parse("{\"emotes\":[" + WAVE + "]}"));
        assertEquals(Map.of(), EmoteCatalog.parse("[]"));
    }

    @Test
    void skipsUnusableEntriesAndKeepsTheFirstDuplicate() {
        String json = "[null,5,{},{\"name\":\"nourl\"},{\"name\":7,\"url\":\"" + WAVE_URL + "\"},"
                + entry("1", "bad name", false, WAVE_URL) + ","
                + entry("1", "elsewhere", false, "https://example.com/emojis/123456789012345678.png") + ","
                + WAVE + "," + entry("223456789012345678", "wave", true, DANCE_URL) + "]";
        assertEquals(Map.of("wave", WAVE_URL), EmoteCatalog.parse(json));
    }

    @Test
    void rejectsOtherDocuments() {
        for (String json : List.of("", "{}", "{\"emotes\":{}}", "\"text\"", "[")) {
            assertThrows(JsonParseException.class, () -> EmoteCatalog.parse(json), json);
        }
    }

    @Test
    void onlyTemporaryStatusesAreRetriedWithACappedDelay() {
        assertTrue(EmoteCatalog.isTransient(503));
        assertTrue(EmoteCatalog.isTransient(429));
        assertFalse(EmoteCatalog.isTransient(302));
        assertFalse(EmoteCatalog.isTransient(404));
        assertEquals(Duration.ofSeconds(5), EmoteCatalog.retryDelay(Duration.ofSeconds(5), 0));
        assertEquals(Duration.ofSeconds(20), EmoteCatalog.retryDelay(Duration.ofSeconds(5), 2));
        assertEquals(Duration.ofMinutes(5), EmoteCatalog.retryDelay(Duration.ofSeconds(5), Integer.MAX_VALUE));
    }

    @ParameterizedTest
    @ValueSource(ints = {302, 400, 401, 403, 404})
    void aRefusalTellsItsStatus(int status) {
        serveStatus(status);
        EmoteCatalog.RejectedException refused = assertThrows(EmoteCatalog.RejectedException.class, this::fetch);
        assertEquals(status, refused.status());
        assertEquals("The server answered with HTTP " + status, refused.getMessage());
    }

    @Test
    void tooManyRequestsAreToldApartFromABusyServer() {
        serveStatus(429);
        assertThrows(EmoteCatalog.RateLimitedException.class, this::fetch);
    }

    @ParameterizedTest
    @ValueSource(ints = {425, 500, 503})
    void aBusyServerIsNeitherRefusingNorLimiting(int status) {
        serveStatus(status);
        IOException busy = assertThrows(IOException.class, this::fetch);
        assertEquals(IOException.class, busy.getClass());
        assertEquals("The server answered with HTTP " + status, busy.getMessage());
    }

    @Test
    void retriesAnUnavailableServerAndCachesTheResult() throws Exception {
        String json = "[" + WAVE + "]";
        server.createContext("/emotes", exchange -> {
            boolean available = requests.incrementAndGet() > 2;
            byte[] body = (available ? json : "busy").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(available ? 200 : 503, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        refresh(Duration.ofSeconds(5));
        assertEquals(3, requests.get());
        assertEquals(List.of("wave"), EmoteCatalog.names());
        assertEquals(WAVE_URL, EmoteCatalog.url("wave"));
        assertNull(EmoteCatalog.url("missing"));
        assertEquals(json, Files.readString(cache));
    }

    @Test
    void retriesAStalledBody() throws Exception {
        server.createContext("/emotes", exchange -> {
            byte[] body = ("[" + WAVE + "]").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            if (requests.incrementAndGet() == 1) {
                exchange.getResponseBody().write(body, 0, 1);
                exchange.getResponseBody().flush();
                return;
            }
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        refresh(Duration.ofSeconds(1));
        assertEquals(2, requests.get());
        assertEquals(List.of("wave"), EmoteCatalog.names());
    }

    @Test
    void redirectsAreNotFollowedAndTheCacheIsKept() throws Exception {
        cacheDance();
        server.createContext("/emotes", exchange -> {
            requests.incrementAndGet();
            exchange.getResponseHeaders().add("Location", "/moved");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        server.createContext("/moved", exchange -> {
            requests.incrementAndGet();
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        refresh(Duration.ofSeconds(5));
        assertEquals(1, requests.get());
        assertEquals(List.of("Dance_1"), EmoteCatalog.names());
    }

    @Test
    void oversizedListsAreRejectedAndTheCacheIsKept() throws Exception {
        cacheDance();
        server.createContext("/emotes", exchange -> {
            requests.incrementAndGet();
            exchange.sendResponseHeaders(200, 0);
            try (exchange) {
                exchange.getResponseBody().write(new byte[EmoteCatalog.MAX_BYTES + 1]);
            }
        });
        refresh(Duration.ofSeconds(5));
        assertEquals(1, requests.get());
        assertEquals(List.of("Dance_1"), EmoteCatalog.names());
    }

    @Test
    void theListIsFetchedFromTheConfiguredApiBase() throws Exception {
        serveWave("/prefix/clanker/api/v1/emotes");
        refreshConfigured("{\"apiBaseUrl\":\"" + origin() + "/prefix/\",\"emotesUrl\":\"" + origin() + "/legacy\"}");
        assertEquals(1, requests.get());
        assertEquals(List.of("wave"), EmoteCatalog.names());
    }

    @Test
    void theListIsFetchedFromALegacyEmotesUrl() throws Exception {
        serveWave("/legacy");
        refreshConfigured("{\"emotesUrl\":\"" + origin() + "/legacy\"}");
        assertEquals(1, requests.get());
        assertEquals(List.of("wave"), EmoteCatalog.names());
    }

    @Test
    void withoutAConfiguredUrlTheRefreshEndsAndTheCacheFileIsKept() throws Exception {
        cacheDance();
        refreshConfigured("{}");
        assertEquals("[" + DANCE + "]", Files.readString(cache));
    }

    @Test
    void theCachedEmotesOfOneServerAreNotShownForAnother() throws Exception {
        String first = origin() + "/first";
        String second = origin() + "/second";
        Path firstCache = EmoteCatalog.cacheFile(directory, first);
        Path secondCache = EmoteCatalog.cacheFile(directory, second);
        assertNotEquals(firstCache, secondCache);
        assertEquals(directory, firstCache.getParent());
        assertEquals(directory, secondCache.getParent());
        serveWave("/first");
        EmoteCatalog.refresh(first, firstCache, Duration.ofSeconds(5), Duration.ofMillis(1));
        assertEquals(List.of("wave"), EmoteCatalog.names());
        server.removeContext("/first");

        forgetEmotes();
        EmoteCatalog.refresh(second, secondCache, Duration.ofSeconds(5), Duration.ofMillis(1));
        assertEquals(List.of(), EmoteCatalog.names());
        EmoteCatalog.refresh(first, EmoteCatalog.cacheFile(directory, first), Duration.ofSeconds(5), Duration.ofMillis(1));
        assertEquals(List.of("wave"), EmoteCatalog.names());
    }

    @Test
    void noRefreshStartsWithoutAConfiguredUrl() throws Exception {
        ChatConfig.Values original = ChatConfig.current();
        Field refresher = EmoteCatalog.class.getDeclaredField("refresher");
        refresher.setAccessible(true);
        assertNull(refresher.get(null));
        try {
            ChatConfig.set(directory.resolve("betterui-client.json"), ChatConfig.DEFAULTS);
            assertTrue(ChatConfig.discordEmotes());
            EmoteCatalog.onClientSetup(null);
            EmoteCatalog.onClientTick(null);
            assertNull(refresher.get(null));
        } finally {
            ChatConfig.set(directory.resolve("restore.json"), original);
        }
    }

    @Test
    void theServerAddressIsUsedUntilThePlayerLeaves() throws Exception {
        ChatConfig.Values original = ChatConfig.current();
        try {
            ChatConfig.set(directory.resolve("betterui-client.json"), ChatConfig.DEFAULTS);
            ChatConfig.setServerApiBaseUrl("https://bot.example.org/");
            assertEquals("https://bot.example.org", ChatConfig.apiBaseUrl());
            assertEquals("https://bot.example.org/clanker/api/v1/emotes", ChatConfig.emotesUrl());

            ChatConfig.set(directory.resolve("betterui-client.json"), ChatConfig.parse("{\"emotesUrl\":\"https://own.example.org/list\"}"));
            assertEquals("https://own.example.org/list", ChatConfig.emotesUrl());
            ChatConfig.set(directory.resolve("betterui-client.json"), ChatConfig.parse("{\"apiBaseUrl\":\"https://own.example.org\"}"));
            assertEquals("https://own.example.org", ChatConfig.apiBaseUrl());

            ChatConfig.set(directory.resolve("betterui-client.json"), ChatConfig.DEFAULTS);
            ChatConfig.onLoggingOut(null);
            assertEquals("", ChatConfig.apiBaseUrl());
            assertEquals("", ChatConfig.emotesUrl());
        } finally {
            ChatConfig.onLoggingOut(null);
            ChatConfig.set(directory.resolve("restore.json"), original);
        }
    }

    @Test
    void leavingAServerStopsItsRefreshAndForgetsItsEmotes() throws Exception {
        ChatConfig.Values original = ChatConfig.current();
        Field refresher = EmoteCatalog.class.getDeclaredField("refresher");
        Field refreshed = EmoteCatalog.class.getDeclaredField("refreshed");
        refresher.setAccessible(true);
        refreshed.setAccessible(true);
        CountDownLatch asked = new CountDownLatch(1);
        CountDownLatch answer = new CountDownLatch(1);
        server.createContext("/emotes", exchange -> {
            asked.countDown();
            try {
                answer.await();
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            }
            exchange.close();
        });
        Files.createDirectories(cache.getParent());
        Files.writeString(cache, "[" + DANCE + "]");
        Thread old = Thread.ofVirtual().start(() -> {
            try {
                refresh(Duration.ofSeconds(10));
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            }
        });
        try {
            ChatConfig.set(directory.resolve("betterui-client.json"), ChatConfig.DEFAULTS);
            assertTrue(asked.await(5, TimeUnit.SECONDS));
            assertEquals(List.of("Dance_1"), EmoteCatalog.names());
            refresher.set(null, old);
            refreshed.set(null, origin() + "/emotes");
            EmoteCatalog.onClientTick(null);
            assertEquals(List.of(), EmoteCatalog.names());
            assertNull(refresher.get(null));
            assertTrue(old.join(Duration.ofSeconds(5)));
            assertEquals(List.of(), EmoteCatalog.names());
        } finally {
            answer.countDown();
            refresher.set(null, null);
            refreshed.set(null, "");
            ChatConfig.set(directory.resolve("restore.json"), original);
        }
    }

    private static void forgetEmotes() throws ReflectiveOperationException {
        Field emotes = EmoteCatalog.class.getDeclaredField("emotes");
        emotes.setAccessible(true);
        emotes.set(null, Map.of());
    }

    private void serveWave(String path) {
        server.createContext(path, exchange -> {
            requests.incrementAndGet();
            byte[] body = ("[" + WAVE + "]").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
    }

    private void serveStatus(int status) {
        server.createContext("/emotes", exchange -> {
            exchange.sendResponseHeaders(status, -1);
            exchange.close();
        });
    }

    private String fetch() throws IOException, InterruptedException {
        Duration timeout = Duration.ofSeconds(5);
        URI uri = URI.create(origin() + "/emotes");
        return EmoteCatalog.fetch(EmoteCatalog.client(timeout), EmoteCatalog.request(uri, timeout), timeout);
    }

    private void refreshConfigured(String config) throws InterruptedException {
        ChatConfig.Values original = ChatConfig.current();
        try {
            ChatConfig.set(directory.resolve("betterui-client.json"), ChatConfig.parse(config));
            EmoteCatalog.refresh(ChatConfig.emotesUrl(), cache, Duration.ofSeconds(5), Duration.ofMillis(1));
        } finally {
            ChatConfig.set(directory.resolve("restore.json"), original);
        }
    }

    private void cacheDance() throws IOException {
        Files.createDirectories(cache.getParent());
        Files.writeString(cache, "[" + DANCE + "]");
    }

    private void refresh(Duration timeout) throws InterruptedException {
        EmoteCatalog.refresh(origin() + "/emotes", cache, timeout, Duration.ofMillis(1));
    }

    private String origin() {
        String host = server.getAddress().getAddress().getHostAddress();
        if (host.contains(":")) {
            host = "[" + host + "]";
        }
        return "http://" + host + ":" + server.getAddress().getPort();
    }

    private static String entry(String id, String name, boolean animated, String url) {
        return "{\"id\":\"" + id + "\",\"name\":\"" + name + "\",\"animated\":" + animated + ",\"url\":\"" + url + "\"}";
    }
}
