import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;

/**
 * Plays GitHub for one game on this computer, as described in docs/building.md. The game under test is the real jar: it
 * reaches this program through the proxy and certificate settings that every Java program has.
 */
public final class UpdateStandIn {
    private static final Set<String> HOSTS = Set.of("api.github.com", "github.com", "release-assets.githubusercontent.com");
    private static final Pattern NAME = Pattern.compile("betterui-neoforge-1\\.21\\.1-([0-9.]+)\\.jar");
    private static final char[] PASSWORD = "changeit".toCharArray();

    private UpdateStandIn() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 3) {
            System.err.println("java tools/UpdateStandIn.java <work folder> <proxy port> <release jar> [silent|slow|checksum]");
            System.exit(2);
        }
        System.setProperty("sun.net.httpserver.nodelay", "true");
        Path work = Files.createDirectories(Path.of(args[0]));
        String mode = args.length > 3 ? args[3] : "";
        Matcher name = NAME.matcher(Path.of(args[2]).getFileName().toString());
        if (!name.matches()) {
            throw new IllegalArgumentException("Not the name of a release: " + args[2]);
        }
        byte[] jar = Files.readAllBytes(Path.of(args[2]));
        String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(mode.equals("checksum") ? new byte[0] : jar));
        String release = """
                {"tag_name":"v%s","draft":false,"prerelease":false,"assets":[{"name":"%s","size":%d,"digest":"sha256:%s"}]}"""
                .formatted(name.group(1), name.group(), jar.length, sha);

        InetAddress local = InetAddress.getByName("127.0.0.1");
        HttpsServer github = HttpsServer.create(new InetSocketAddress(local, 0), 0);
        github.setHttpsConfigurator(new HttpsConfigurator(certificate(work)));
        github.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        github.createContext("/", exchange -> {
            String host = exchange.getRequestHeaders().getFirst("Host");
            String path = exchange.getRequestURI().getPath();
            System.out.println(host + path);
            if (mode.equals("silent")) {
                return;
            }
            if (host.equals("api.github.com") && path.equals("/repos/sennecools/Better-UI/releases/latest")) {
                answer(exchange, 200, release.getBytes(StandardCharsets.UTF_8), false);
            } else if (path.equals("/sennecools/Better-UI/releases/download/v" + name.group(1) + "/" + name.group())) {
                exchange.getResponseHeaders().set("Location", "https://release-assets.githubusercontent.com/file");
                answer(exchange, 302, new byte[0], false);
            } else if (path.equals("/file")) {
                answer(exchange, 200, jar, mode.equals("slow"));
            } else {
                answer(exchange, 404, new byte[0], false);
            }
        });
        github.start();
        try (ServerSocket proxy = new ServerSocket(Integer.parseInt(args[1]), 50, local)) {
            System.out.println("Ready. Start the game with: -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=" + args[1]
                    + " -Djavax.net.ssl.trustStore=" + work.resolve("trust.p12").toAbsolutePath() + " -Djavax.net.ssl.trustStorePassword=changeit");
            while (true) {
                Socket game = proxy.accept();
                Thread.startVirtualThread(() -> tunnel(game, github.getAddress()));
            }
        }
    }

    private static void answer(HttpExchange exchange, int status, byte[] body, boolean slow) throws IOException {
        exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            int step = slow ? Math.max(1, body.length / 100) : Math.max(1, body.length);
            for (int sent = 0; sent < body.length; sent += step) {
                out.write(body, sent, Math.min(step, body.length - sent));
                if (slow) {
                    out.flush();
                    Thread.sleep(100);
                }
            }
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
    }

    /** Only the hosts of GitHub exist here, so a test never reaches the internet. */
    private static void tunnel(Socket game, InetSocketAddress github) {
        try (game; Socket server = new Socket()) {
            ByteArrayOutputStream head = new ByteArrayOutputStream();
            InputStream in = game.getInputStream();
            while (!head.toString(StandardCharsets.US_ASCII).endsWith("\r\n\r\n")) {
                int next = in.read();
                if (next < 0 || head.size() > 8192) {
                    return;
                }
                head.write(next);
            }
            String[] request = head.toString(StandardCharsets.US_ASCII).split("[ :]", 3);
            if (!request[0].equals("CONNECT") || !HOSTS.contains(request[1])) {
                game.getOutputStream().write("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                return;
            }
            server.connect(github);
            server.setTcpNoDelay(true);
            game.setTcpNoDelay(true);
            game.getOutputStream().write("HTTP/1.1 200 OK\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
            Thread back = Thread.startVirtualThread(() -> copy(server, game));
            copy(game, server);
            back.join();
        } catch (IOException closed) {
            System.out.println("Connection closed: " + closed.getMessage());
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
    }

    private static void copy(Socket from, Socket to) {
        try {
            from.getInputStream().transferTo(to.getOutputStream());
            to.shutdownOutput();
        } catch (IOException closed) {
            // The other side hung up, which ends the connection.
        }
    }

    private static SSLContext certificate(Path work) throws Exception {
        Path keys = work.resolve("keys.p12");
        if (Files.notExists(keys)) {
            StringBuilder names = new StringBuilder("SAN=");
            HOSTS.forEach(host -> names.append(names.length() > 4 ? "," : "").append("dns:").append(host));
            keytool("-genkeypair", "-alias", "standin", "-keyalg", "EC", "-dname", "CN=Better-UI test", "-ext", names.toString(), "-validity", "30",
                    "-storetype", "PKCS12", "-keystore", keys.toString(), "-storepass", new String(PASSWORD));
            Path file = work.resolve("standin.crt");
            keytool("-exportcert", "-alias", "standin", "-keystore", keys.toString(), "-storepass", new String(PASSWORD), "-file", file.toString());
            keytool("-importcert", "-noprompt", "-alias", "standin", "-file", file.toString(), "-storetype", "PKCS12",
                    "-keystore", work.resolve("trust.p12").toString(), "-storepass", new String(PASSWORD));
        }
        KeyStore store = KeyStore.getInstance("PKCS12");
        try (InputStream in = Files.newInputStream(keys)) {
            store.load(in, PASSWORD);
        }
        KeyManagerFactory own = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        own.init(store, PASSWORD);
        SSLContext tls = SSLContext.getInstance("TLS");
        tls.init(own.getKeyManagers(), null, null);
        return tls;
    }

    private static void keytool(String... arguments) throws Exception {
        String[] command = new String[arguments.length + 1];
        command[0] = Path.of(System.getProperty("java.home"), "bin", "keytool").toString();
        System.arraycopy(arguments, 0, command, 1, arguments.length);
        if (new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor() != 0) {
            throw new IOException("keytool failed");
        }
    }
}
