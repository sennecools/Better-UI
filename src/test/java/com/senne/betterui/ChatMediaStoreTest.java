package com.senne.betterui;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Downloads only from a server on the loopback address. */
@Timeout(20)
class ChatMediaStoreTest {
    private static final int CHUNK = 1 << 20;
    private static final long UNDECLARED = 0;
    private static final long NO_BODY = -1;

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

        assertEquals("image/gif, image/webp, image/png, image/jpeg", accepted.get());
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

    @Test
    void doesNotFollowRedirects() {
        AtomicInteger followed = new AtomicInteger();
        server.createContext("/target", exchange -> {
            followed.incrementAndGet();
            exchange.sendResponseHeaders(200, NO_BODY);
            exchange.close();
        });
        server.createContext("/redirect", exchange -> {
            exchange.getResponseHeaders().add("Location", "/target");
            exchange.sendResponseHeaders(302, NO_BODY);
            exchange.close();
        });
        assertEquals("Status 302", failure(address("/redirect")));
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
        IOException slow = assertThrows(IOException.class, () -> impatient.download(address("/stalled")));
        assertEquals("Took longer than 1 seconds", slow.getMessage());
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

    private ChatMediaStore store(long maxBytes, int maxFiles) {
        return new ChatMediaStore(folder, maxBytes, maxFiles, Duration.ofSeconds(10));
    }

    private byte[] download(URI uri) throws IOException {
        return store(1, 1).download(uri);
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
