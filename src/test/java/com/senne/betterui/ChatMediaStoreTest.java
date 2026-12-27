package com.senne.betterui;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Downloads only from a server on the loopback address. */
@Timeout(20)
class ChatMediaStoreTest {
    private static final int CHUNK = 1 << 20;
    private static final long UNDECLARED = 0;
    private static final long NO_BODY = -1;
    private static final String FILE = "/attachments/1187654321098765432/1298765432109876543/screenshot.png";
    private static final String SIGNATURE = "ex=6a3f1b2c&is=6a3dc9ac&hm=" + "0123456789abcdef".repeat(4);
    private static final String UNMEASURED = "https://cdn.discordapp.com" + FILE + "?" + SIGNATURE;
    private static final String ORIGINAL = UNMEASURED + "&width=5120&height=1440";
    private static final String COPY = "https://media.discordapp.net" + FILE + "?" + SIGNATURE + "&format=webp&width=512&height=144&animated=true";
    private static final String UNSIZED = "https://media.discordapp.net" + FILE + "?" + SIGNATURE + "&format=webp&animated=true";
    private static final String TENOR = "https://media.tenor.com/AbC-123_x/cat-dance.gif";
    private static final String KLIPY = "https://static.klipy.com/ii/a/cat.gif";
    private static final String PROXIED_KLIPY = "https://images-ext-1.discordapp.net/external/AbC-123_x/https/static.klipy.com/some.gif";
    private static final String PROXIED_OTHER = "https://images-ext-1.discordapp.net/external/AbC-123_x/https/example.com/some.gif";

    @TempDir
    private Path folder;
    private final CountDownLatch finished = new CountDownLatch(1);
    private final ExecutorService handlers = Executors.newCachedThreadPool();
    private HttpServer server;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(handlers);
        server.start();
    }

    @AfterEach
    void stopServer() {
        finished.countDown();
        server.stop(0);
        handlers.shutdownNow();
    }

    @Test
    void downloadsUpToTheLimit() throws IOException {
        URI uri = serve(200, "image/png", UNDECLARED, ChatUrls.MAX_BYTES / CHUNK);
        assertEquals(ChatUrls.MAX_BYTES, download(uri).length);
    }

    @Test
    void asksForEveryFormatThatDecodes() throws IOException {
        AtomicReference<String> accepted = new AtomicReference<>();
        server.createContext("/accept", exchange -> {
            accepted.set(exchange.getRequestHeaders().getFirst("Accept"));
            exchange.getResponseHeaders().set("Content-Type", "image/webp");
            exchange.sendResponseHeaders(200, NO_BODY);
            exchange.close();
        });
        download(address("/accept"));

        assertEquals("image/gif, image/webp, image/apng, image/png, image/jpeg, image/bmp", accepted.get());
    }

    @Test
    void acceptsADeclaredSizeAtTheLimit() throws IOException {
        URI uri = serve(200, "image/png", ChatUrls.MAX_BYTES, ChatUrls.MAX_BYTES / CHUNK);
        assertEquals(ChatUrls.MAX_BYTES, download(uri).length);
    }

    @Test
    void sendsTheSignedQueryUnchanged() throws IOException {
        AtomicReference<String> query = new AtomicReference<>();
        server.createContext("/signed", exchange -> {
            query.set(exchange.getRequestURI().getRawQuery());
            exchange.getResponseHeaders().set("Content-Type", "image/webp");
            exchange.sendResponseHeaders(200, NO_BODY);
            exchange.close();
        });
        String signed = SIGNATURE + "&format=webp&width=512&height=144&animated=true";
        download(address("/signed?" + signed));

        assertEquals(signed, query.get());
    }

    @Test
    void stopsAStreamOverTheLimit() {
        URI uri = serve(200, "image/png", UNDECLARED, ChatUrls.MAX_BYTES / CHUNK + 1);
        assertEquals("Too large", failure(uri));
    }

    @Test
    void refusesADeclaredSizeOverTheLimit() {
        assertEquals("Too large", failure(serve(200, "image/png", ChatUrls.MAX_BYTES + 1L, 0)));
    }

    @ParameterizedTest
    @CsvSource({"404, image/png, Status 404", "500, image/png, Status 500", "200, text/html, Not an image"})
    void refusesOtherResponses(int status, String type, String reason) {
        assertEquals(reason, failure(serve(status, type, UNDECLARED, 1)));
    }

    @ParameterizedTest
    @ValueSource(ints = {301, 302, 303, 307, 308})
    void doesNotFollowRedirects(int status) {
        AtomicInteger followed = new AtomicInteger();
        server.createContext("/target", exchange -> {
            followed.incrementAndGet();
            exchange.sendResponseHeaders(200, NO_BODY);
            exchange.close();
        });
        server.createContext("/redirect", exchange -> {
            exchange.getResponseHeaders().add("Location", "/target");
            exchange.sendResponseHeaders(status, NO_BODY);
            exchange.close();
        });
        assertEquals("Status " + status, failure(address("/redirect")));
        assertEquals(0, followed.get());
    }

    @Test
    void givesUpOnABodyThatStalls() {
        server.createContext("/stalled", exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "image/png");
            exchange.sendResponseHeaders(200, UNDECLARED);
            exchange.getResponseBody().write(1);
            exchange.getResponseBody().flush();
            awaitEnd();
        });
        ChatMediaStore impatient = new ChatMediaStore(folder, 1, 1, Duration.ofSeconds(1));
        ChatMediaStore.Source attempts = impatient.downloads();
        IOException slow = assertThrows(IOException.class, () -> attempts.download(address("/stalled")));
        assertEquals("Took longer than 1 seconds", slow.getMessage());
        IOException expired = assertThrows(IOException.class, () -> attempts.download(address("/original")));
        assertEquals("No time left to try another image", expired.getMessage());
    }

    @Test
    void replacesAStoredImage() throws IOException {
        ChatMediaStore store = store(1000, 10);
        assertNull(store.read("a"));
        store.write("a", new byte[100]);
        store.write("a", new byte[] {1, 2, 3});
        assertArrayEquals(new byte[] {1, 2, 3}, store.read("a"));
        assertEquals(1, storedFiles());
    }

    @Test
    void dropsTheLeastRecentlyReadOverTheByteLimit() throws IOException {
        ChatMediaStore store = store(250, 10);
        store.write("a", new byte[100]);
        ageStoredFiles();
        store.write("b", new byte[100]);
        ageStoredFiles();
        assertNotNull(store.read("a"));
        store.write("c", new byte[100]);
        assertNotNull(store.read("a"));
        assertNull(store.read("b"));
        assertNotNull(store.read("c"));
    }

    @Test
    void dropsTheOldestOverTheFileLimit() throws IOException {
        ChatMediaStore store = store(1000, 2);
        for (String url : new String[] {"a", "b", "c"}) {
            ageStoredFiles();
            store.write(url, new byte[1]);
        }
        assertNull(store.read("a"));
        assertNotNull(store.read("b"));
        assertNotNull(store.read("c"));
        assertEquals(2, storedFiles());
    }

    @Test
    void drawsTheSmallCopyAndStoresItUnderTheOriginal() throws IOException {
        FakeSource source = new FakeSource(Map.of(COPY, "copy", UNSIZED, "unsized", ORIGINAL, "original"));
        assertEquals("copy", load(ORIGINAL, source));
        assertStoredOnlyUnderTheOriginal("copy");

        assertEquals("copy", load(ORIGINAL, source));
        assertEquals(List.of(COPY), source.asked);
    }

    @Test
    void loadsTheUnsizedCopyWhenTheSmallOneCannotBeDownloaded() throws IOException {
        FakeSource source = new FakeSource(Map.of(UNSIZED, "unsized", ORIGINAL, "original"));
        assertEquals("unsized", load(ORIGINAL, source));
        assertEquals(List.of(COPY, UNSIZED), source.asked);
        assertStoredOnlyUnderTheOriginal("unsized");

        assertEquals("unsized", load(ORIGINAL, source));
        assertEquals(List.of(COPY, UNSIZED), source.asked);
    }

    @Test
    void loadsTheOriginalWhenNoCopyCanBeDownloaded() throws IOException {
        FakeSource source = new FakeSource(Map.of(ORIGINAL, "original"));
        assertEquals("original", load(ORIGINAL, source));
        assertEquals(List.of(COPY, UNSIZED, ORIGINAL), source.asked);
        assertStoredOnlyUnderTheOriginal("original");
    }

    @ParameterizedTest
    @ValueSource(strings = {"corrupt", "crash"})
    void loadsTheNextAddressWhenACopyDoesNotDecode(String broken) throws IOException {
        FakeSource small = new FakeSource(Map.of(COPY, broken, UNSIZED, "unsized", ORIGINAL, "original"));
        assertEquals("unsized", load(ORIGINAL, small));
        assertEquals(List.of(COPY, UNSIZED), small.asked);
        assertStoredOnlyUnderTheOriginal("unsized");

        Files.delete(onlyStoredFile());
        FakeSource both = new FakeSource(Map.of(COPY, broken, UNSIZED, broken, ORIGINAL, "original"));
        assertEquals("original", load(ORIGINAL, both));
        assertEquals(List.of(COPY, UNSIZED, ORIGINAL), both.asked);
        assertStoredOnlyUnderTheOriginal("original");
    }

    @Test
    void storesNothingWhenNoAddressDecodes() throws IOException {
        FakeSource source = new FakeSource(Map.of(COPY, "corrupt", UNSIZED, "corrupt", ORIGINAL, "corrupt"));
        assertThrows(IOException.class, () -> load(ORIGINAL, source));
        assertEquals(List.of(COPY, UNSIZED, ORIGINAL), source.asked);
        assertEquals(0, storedFiles());
    }

    @Test
    void reportsTheFailureOfTheOriginal() {
        FakeSource source = new FakeSource(Map.of(COPY, "corrupt", UNSIZED, "corrupt"));
        assertEquals("Status 404", assertThrows(IOException.class, () -> load(ORIGINAL, source)).getMessage());
    }

    @Test
    void asksOnceForTheUnsizedCopyWhenTheSizeIsUnknown() throws IOException {
        FakeSource missing = new FakeSource(Map.of());
        assertThrows(IOException.class, () -> load(UNMEASURED, missing));
        assertEquals(List.of(UNSIZED, UNMEASURED), missing.asked);

        FakeSource source = new FakeSource(Map.of(UNSIZED, "unsized"));
        assertEquals("unsized", load(UNMEASURED, source));
        assertEquals(List.of(UNSIZED), source.asked);
        assertEquals("unsized", stored(UNMEASURED));
    }

    @Test
    void neverAsksTwiceWhenTheUrlIsAlreadyACopy() {
        FakeSource unsized = new FakeSource(Map.of());
        assertThrows(IOException.class, () -> load(UNSIZED, unsized));
        assertEquals(List.of(UNSIZED), unsized.asked);

        FakeSource sized = new FakeSource(Map.of());
        assertThrows(IOException.class, () -> load(COPY, sized));
        assertEquals(List.of(COPY, UNSIZED), sized.asked);
    }

    @Test
    void asksOnceForAnImageWithoutACopy() throws IOException {
        FakeSource missing = new FakeSource(Map.of());
        assertThrows(IOException.class, () -> load(TENOR, missing));
        assertEquals(List.of(TENOR), missing.asked);

        assertEquals("gif", load(TENOR, new FakeSource(Map.of(TENOR, "gif"))));
        assertEquals("gif", stored(TENOR));
    }

    @ParameterizedTest
    @ValueSource(strings = {"corrupt", "crash"})
    void replacesAStoredImageThatDoesNotDecode(String unusable) throws IOException {
        store(1000, 10).write(ORIGINAL, bytes(unusable));
        FakeSource source = new FakeSource(Map.of(COPY, "copy"));
        assertEquals("copy", load(ORIGINAL, source));
        assertEquals(List.of(COPY), source.asked);
        assertEquals("copy", stored(ORIGINAL));
    }

    @Test
    void drawsAnImageThatCannotBeStored() throws IOException {
        Path notAFolder = Files.writeString(folder.resolve("file"), "");
        ChatMediaStore unwritable = new ChatMediaStore(notAFolder, 1000, 10, Duration.ofSeconds(10));
        FakeSource source = new FakeSource(Map.of(COPY, "copy"));
        assertEquals("copy", unwritable.load(ORIGINAL, source, ChatMediaStoreTest::decode));
        assertEquals(List.of(COPY), source.asked);
    }

    @ParameterizedTest
    @ValueSource(strings = {KLIPY, PROXIED_KLIPY})
    void neverStoresKlipy(String url) throws IOException {
        Path unused = folder.resolve("unused");
        ChatMediaStore store = new ChatMediaStore(unused, 1000, 10, Duration.ofSeconds(10));
        FakeSource source = new FakeSource(Map.of(url, "gif"));
        assertEquals("gif", store.load(url, source, ChatMediaStoreTest::decode));
        assertEquals("gif", store.load(url, source, ChatMediaStoreTest::decode));
        assertEquals(List.of(url, url), source.asked);
        assertFalse(Files.exists(unused));
    }

    @ParameterizedTest
    @ValueSource(strings = {KLIPY, PROXIED_KLIPY})
    void deletesTheKlipyFileOfAnOlderVersionWithoutReadingIt(String url) throws IOException {
        ChatMediaStore store = store(1000, 10);
        store.write(url, bytes("old"));
        store.write(TENOR, bytes("other"));
        assertEquals("new", load(url, new FakeSource(Map.of(url, "new"))));
        assertNull(stored(url));
        assertEquals("other", stored(TENOR));
    }

    @ParameterizedTest
    @ValueSource(strings = {KLIPY, PROXIED_KLIPY})
    void deletesTheOldKlipyFileEvenWhenTheDownloadFails(String url) throws IOException {
        store(1000, 10).write(url, bytes("old"));
        assertThrows(IOException.class, () -> load(url, new FakeSource(Map.of())));
        assertEquals(0, storedFiles());
    }

    @ParameterizedTest
    @CsvSource({
        "https://images-ext-2.discordapp.net/external/a/https/static.klipy.com/some.gif, true",
        "https://images-ext-1.discordapp.net/external/a/%3Fx%3D1/https/static.klipy.com/some.gif, true",
        "https://images-ext-1.discordapp.net/external/a/https/Static.KLIPY.com/some.gif?width=100, true",
        "https://images-ext-1.discordapp.net/external/a/https/evilklipy.com/some.gif, false",
        "https://images-ext-1.discordapp.net/external/a/https/static.klipy.com.example.com/some.gif, false",
        "https://images-ext-1.discordapp.net/external/a/https/example.com/klipy.com/some.gif, false",
        "https://images-ext-1.discordapp.net/external/a/https/example.com/some.gif?u=/https/static.klipy.com/, false"
    })
    void recognisesKlipyBehindTheDiscordProxy(String url, boolean memoryOnly) {
        assertEquals(memoryOnly, ChatMediaStore.memoryOnly(url));
    }

    @Test
    void storesOtherImagesFromTheDiscordProxy() throws IOException {
        assertEquals("gif", load(PROXIED_OTHER, new FakeSource(Map.of(PROXIED_OTHER, "gif"))));
        assertEquals("gif", stored(PROXIED_OTHER));
    }

    private static final class FakeSource implements ChatMediaStore.Source {
        final List<String> asked = new ArrayList<>();
        private final Map<String, String> files;

        FakeSource(Map<String, String> files) {
            this.files = new HashMap<>(files);
        }

        @Override
        public byte[] download(URI uri) throws IOException {
            asked.add(uri.toString());
            String file = files.get(uri.toString());
            if (file == null) {
                throw new IOException("Status 404");
            }
            return bytes(file);
        }
    }

    private static String decode(byte[] bytes) throws IOException {
        String text = new String(bytes, StandardCharsets.UTF_8);
        if (text.equals("corrupt")) {
            throw new IOException("Not an image");
        }
        if (text.equals("crash")) {
            throw new IllegalArgumentException("Broken image");
        }
        return text;
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private void assertStoredOnlyUnderTheOriginal(String expected) throws IOException {
        assertEquals(expected, stored(ORIGINAL));
        assertNull(stored(COPY));
        assertNull(stored(UNSIZED));
        assertEquals(1, storedFiles());
    }

    private Path onlyStoredFile() throws IOException {
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder)) {
            return files.iterator().next();
        }
    }

    private String load(String url, FakeSource source) throws IOException {
        return store(1000, 10).load(url, source, ChatMediaStoreTest::decode);
    }

    private String stored(String url) throws IOException {
        byte[] bytes = store(1000, 10).read(url);
        return bytes == null ? null : new String(bytes, StandardCharsets.UTF_8);
    }

    private ChatMediaStore store(long maxBytes, int maxFiles) {
        return new ChatMediaStore(folder, maxBytes, maxFiles, Duration.ofSeconds(10));
    }

    private byte[] download(URI uri) throws IOException {
        return store(1, 1).downloads().download(uri);
    }

    private String failure(URI uri) {
        return assertThrows(IOException.class, () -> download(uri)).getMessage();
    }

    private URI serve(int status, String type, long declared, int chunks) {
        server.createContext("/image", exchange -> {
            exchange.getResponseHeaders().add("Content-Type", type);
            exchange.sendResponseHeaders(status, declared);
            OutputStream body = exchange.getResponseBody();
            for (int sent = 0; sent < chunks; sent++) {
                body.write(new byte[CHUNK]);
            }
            body.flush();
            if (declared > 0) {
                awaitEnd();
            }
            exchange.close();
        });
        return address("/image");
    }

    private URI address(String path) {
        InetAddress loopback = InetAddress.getLoopbackAddress();
        String host = loopback instanceof Inet6Address ? "[" + loopback.getHostAddress() + "]" : loopback.getHostAddress();
        return URI.create("http://" + host + ":" + server.getAddress().getPort() + path);
    }

    private void awaitEnd() {
        try {
            finished.await();
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
    }

    // Keeps the order of last use independent of how fine the file system's timestamps are.
    private void ageStoredFiles() throws IOException {
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder)) {
            for (Path file : files) {
                long modified = Files.getLastModifiedTime(file).toMillis();
                Files.setLastModifiedTime(file, FileTime.fromMillis(modified - 60_000));
            }
        }
    }

    private int storedFiles() throws IOException {
        int count = 0;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder)) {
            for (Path ignored : files) {
                count++;
            }
        }
        return count;
    }
}
