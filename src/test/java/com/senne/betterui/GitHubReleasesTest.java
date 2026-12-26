package com.senne.betterui;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Runs against two local https servers: one plays GitHub, the other its file host. */
class GitHubReleasesTest {
    private static final String SHA = "0".repeat(64);
    private static final Release RELEASE = new Release(new ModVersion(3, 3, 1), 4, SHA);
    private static final String FILE = "/files/v3.3.1/betterui-neoforge-1.21.1-3.3.1.jar";
    private static final byte[] JAR = {1, 2, 3, 4};
    private static SSLContext tls;

    private final List<String> requests = new CopyOnWriteArrayList<>();
    private final List<String> agents = new CopyOnWriteArrayList<>();
    private HttpsServer server;
    private HttpsServer fileServer;
    private GitHubReleases github;

    @BeforeAll
    static void createCertificate(@TempDir Path directory) throws Exception {
        Path file = directory.resolve("test.p12");
        char[] password = "password".toCharArray();
        Process keytool = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "keytool").toString(),
                "-genkeypair", "-alias", "test", "-keyalg", "EC", "-dname", "CN=test", "-ext", "SAN=ip:127.0.0.1",
                "-validity", "2", "-storetype", "PKCS12", "-keystore", file.toString(), "-storepass", new String(password))
                .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        assertEquals(0, keytool.waitFor());
        KeyStore keys = KeyStore.getInstance("PKCS12");
        try (InputStream in = Files.newInputStream(file)) {
            keys.load(in, password);
        }
        KeyManagerFactory own = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        own.init(keys, password);
        KeyStore trusted = KeyStore.getInstance("PKCS12");
        trusted.load(null, null);
        trusted.setCertificateEntry("test", keys.getCertificate("test"));
        TrustManagerFactory trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        trust.init(trusted);
        tls = SSLContext.getInstance("TLS");
        tls.init(own.getKeyManagers(), trust.getTrustManagers(), null);
    }

    @BeforeEach
    void startServer() throws IOException {
        server = start();
        fileServer = start();
        github = new GitHubReleases(GitHubReleases.client().sslContext(tls).build(),
                URI.create(origin() + "/latest"), origin() + "/files/", Set.of(fileHost()));
    }

    private static HttpsServer start() throws IOException {
        HttpsServer server = HttpsServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        server.setHttpsConfigurator(new HttpsConfigurator(tls));
        server.start();
        return server;
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
        fileServer.stop(0);
    }

    @Test
    void readsTheNewestReleaseWithoutTellingAnythingAboutThePlayer() throws IOException {
        List<String> headers = new CopyOnWriteArrayList<>();
        serve("/latest", exchange -> {
            headers.addAll(exchange.getRequestHeaders().keySet());
            answer(exchange, 200, ReleaseTest.json("3.3.1", 4, SHA).getBytes());
        });
        assertEquals(RELEASE, github.latest());
        assertEquals(List.of("Better-UI"), agents);
        assertTrue(Set.of("User-agent", "Host", "Content-length").containsAll(headers),
                headers.toString());
    }

    @ParameterizedTest
    @ValueSource(ints = {301, 302, 403, 404, 500})
    void neverFollowsOrUsesAnotherAnswerForTheNewestRelease(int status) {
        serve("/latest", exchange -> {
            exchange.getResponseHeaders().set("Location", "https://" + fileHost() + "/moved");
            answer(exchange, status, ReleaseTest.json("3.3.1", 4, SHA).getBytes());
        });
        serve("/moved", exchange -> answer(exchange, 200, ReleaseTest.json("9.9.9", 4, SHA).getBytes()));
        assertThrows(IOException.class, github::latest);
        assertEquals(List.of("/latest"), requests);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{", "{\"message\":\"Not Found\"}"})
    void reportsABrokenAnswerAsAFailure(String body) {
        serve("/latest", exchange -> answer(exchange, 200, body.getBytes()));
        assertThrows(IOException.class, github::latest);
    }

    @Test
    void refusesAnAnswerThatIsTooLarge() {
        serve("/latest", exchange -> answer(exchange, 200, new byte[(1 << 20) + 1]));
        assertThrows(IOException.class, github::latest);
    }

    @Test
    void downloadsTheJarFromTheFileHostWithProgress() throws IOException {
        serve(FILE, exchange -> redirect(exchange, "https://" + fileHost() + "/asset?token=1"));
        serve("/asset", exchange -> answer(exchange, 200, JAR));
        AtomicInteger received = new AtomicInteger();
        assertArrayEquals(JAR, github.download(RELEASE, received::set));
        assertEquals(JAR.length, received.get());
        assertEquals(List.of(FILE, "/asset?token=1"), requests);
        assertEquals(List.of("Better-UI", "Better-UI"), agents);
    }

    @Test
    void refusesARedirectToAnotherHost() {
        serve(FILE, exchange -> redirect(exchange, origin() + "/asset"));
        serve("/asset", exchange -> answer(exchange, 200, JAR));
        assertDownloadRefused();
        assertEquals(List.of(FILE), requests);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "/asset", "file:///etc/passwd", "https://user@%s/asset", "https://%s.example.org/asset",
            "https://%s:1/asset", "::"})
    void refusesAnOddRedirect(String location) {
        serve(FILE, exchange -> redirect(exchange, location.formatted(fileHost())));
        serve("/asset", exchange -> answer(exchange, 200, JAR));
        assertDownloadRefused();
        assertEquals(List.of(FILE), requests);
    }

    @Test
    void refusesARedirectWithoutHttps() throws IOException {
        List<String> plain = new CopyOnWriteArrayList<>();
        HttpServer unsafe = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        unsafe.createContext("/", exchange -> {
            plain.add(exchange.getRequestURI().toString());
            answer(exchange, 200, JAR);
        });
        unsafe.start();
        try {
            String host = "127.0.0.1:" + unsafe.getAddress().getPort();
            GitHubReleases open = new GitHubReleases(GitHubReleases.client().sslContext(tls).build(), URI.create(origin()),
                    origin() + "/files/", Set.of(host));
            serve(FILE, exchange -> redirect(exchange, "http://" + host + "/asset"));
            assertThrows(IOException.class, () -> open.download(RELEASE, received -> { }));
            assertEquals(List.of(), plain);
        } finally {
            unsafe.stop(0);
        }
    }

    @Test
    void stopsAfterTooManyRedirects() {
        serve(FILE, exchange -> redirect(exchange, "https://" + fileHost() + "/loop"));
        serve("/loop", exchange -> redirect(exchange, "https://" + fileHost() + "/loop"));
        assertDownloadRefused();
        assertEquals(4, requests.size());
    }

    @Test
    void stopsADownloadOverTheLimit() {
        AtomicInteger received = new AtomicInteger();
        serve(FILE, exchange -> redirect(exchange, "https://" + fileHost() + "/asset"));
        serve("/asset", exchange -> {
            exchange.sendResponseHeaders(200, 0);
            try (OutputStream out = exchange.getResponseBody()) {
                byte[] chunk = new byte[1 << 20];
                for (int sent = 0; sent <= Release.MAX_BYTES + chunk.length; sent += chunk.length) {
                    out.write(chunk);
                }
            }
        });
        assertThrows(IOException.class, () -> github.download(RELEASE, received::set));
        assertTrue(received.get() <= Release.MAX_BYTES);
    }

    @Test
    void refusesACertificateThatTheGameDoesNotTrust() {
        serve("/latest", exchange -> answer(exchange, 200, ReleaseTest.json("3.3.1", 4, SHA).getBytes()));
        GitHubReleases strict = new GitHubReleases(GitHubReleases.client().build(),
                URI.create(origin() + "/latest"), origin(), Set.of());
        assertThrows(IOException.class, strict::latest);
        assertFalse(requests.contains("/latest"));
    }

    private void assertDownloadRefused() {
        assertThrows(IOException.class, () -> github.download(RELEASE, received -> { }));
    }

    private String origin() {
        return "https://127.0.0.1:" + server.getAddress().getPort();
    }

    private String fileHost() {
        return "127.0.0.1:" + fileServer.getAddress().getPort();
    }

    private interface Handler {
        void handle(HttpExchange exchange) throws IOException;
    }

    private void serve(String path, Handler handler) {
        List.of(server, fileServer).forEach(host -> host.createContext(path, exchange -> {
            requests.add(exchange.getRequestURI().toString());
            agents.addAll(exchange.getRequestHeaders().getOrDefault("User-Agent", List.of("none")));
            handler.handle(exchange);
        }));
    }

    private static void redirect(HttpExchange exchange, String location) throws IOException {
        exchange.getResponseHeaders().set("Location", location);
        answer(exchange, 302, new byte[0]);
    }

    private static void answer(HttpExchange exchange, int status, byte[] body) throws IOException {
        exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }
}
