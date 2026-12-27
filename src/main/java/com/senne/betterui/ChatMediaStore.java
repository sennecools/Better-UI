package com.senne.betterui;

import com.mojang.logging.LogUtils;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

/** Downloads encoded images and keeps the most recently used ones on disk; every method blocks. */
final class ChatMediaStore {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    // Discord's proxy puts the original address, after its query if it has one, in the path.
    private static final Pattern PROXIED_KLIPY = Pattern.compile(
            "https://images-ext-[12]\\.discordapp\\.net/external/[^?#]+/https?/(?:[^/?#]+\\.)?klipy\\.com(?::\\d+)?/.*", Pattern.CASE_INSENSITIVE);
    private final HttpClient client = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(CONNECT_TIMEOUT)
            .build();
    private final Path folder;
    private final long maxBytes;
    private final int maxFiles;
    private final Duration timeout;

    private record Stored(Path path, long bytes, FileTime used) {
    }

    /** Turns the bytes of a file into an image, or throws when they are not one. */
    interface Decoder<T> {
        T decode(byte[] bytes) throws IOException;
    }

    interface Source {
        byte[] download(URI uri) throws IOException;
    }

    ChatMediaStore(Path folder, long maxBytes, int maxFiles, Duration timeout) {
        this.folder = folder;
        this.maxBytes = maxBytes;
        this.maxFiles = maxFiles;
        this.timeout = timeout;
    }

    <T> T load(String url, Decoder<T> decoder) throws IOException {
        return load(url, downloads(), decoder);
    }

    /** The image from disk, or else from the first address that works: Discord's small copy, its full-size copy, the original. */
    <T> T load(String url, Source source, Decoder<T> decoder) throws IOException {
        if (memoryOnly(url)) {
            // Better-UI 3.3.0 also kept these on disk.
            discard(url);
            return decoder.decode(source.download(URI.create(url)));
        }
        try {
            byte[] stored = read(url);
            if (stored != null) {
                return decoder.decode(stored);
            }
        } catch (IOException | RuntimeException unusable) {
            LOGGER.warn("Downloading a chat image again, because the stored one is unusable: {}", unusable.toString());
        }
        Iterator<String> addresses = Stream.of(ChatUrls.copy(url), ChatUrls.unsizedCopy(url), url)
                .filter(Objects::nonNull).distinct().iterator();
        while (true) {
            try {
                return fetch(url, addresses.next(), source, decoder);
            } catch (IOException | RuntimeException failed) {
                if (!addresses.hasNext()) {
                    throw failed;
                }
                // Leaves out the query, which holds the signature.
                LOGGER.warn("Trying the next address of chat image {}: {}", URI.create(url).getRawPath(), failed.toString());
            }
        }
    }

    /** Klipy does not allow copies of its media on disk, also when they come through Discord's proxy. */
    static boolean memoryOnly(String url) {
        return ChatUrls.klipy(url) || PROXIED_KLIPY.matcher(url).matches();
    }

    // Only stores what decodes, and always under the original URL.
    private <T> T fetch(String url, String from, Source source, Decoder<T> decoder) throws IOException {
        byte[] bytes = source.download(URI.create(from));
        T decoded = decoder.decode(bytes);
        try {
            write(url, bytes);
        } catch (IOException | RuntimeException unwritable) {
            LOGGER.warn("Could not cache a chat image on disk", unwritable);
        }
        return decoded;
    }

    private void discard(String url) {
        try {
            Files.deleteIfExists(file(url));
        } catch (IOException undeletable) {
            LOGGER.warn("Could not delete a stored chat image", undeletable);
        }
    }

    @Nullable
    byte[] read(String url) throws IOException {
        Path file = file(url);
        try {
            byte[] bytes;
            try (InputStream in = Files.newInputStream(file)) {
                bytes = in.readNBytes(ChatUrls.MAX_BYTES + 1);
            }
            Files.setLastModifiedTime(file, FileTime.from(Instant.now()));
            return bytes.length > ChatUrls.MAX_BYTES ? null : bytes;
        } catch (NoSuchFileException absent) {
            return null;
        }
    }

    synchronized void write(String url, byte[] bytes) throws IOException {
        Files.createDirectories(folder);
        Path part = Files.createTempFile(folder, "", ".part");
        try {
            Files.write(part, bytes);
            Files.move(part, file(url), StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(part);
        }
        trim();
    }

    // Both Discord previews and the original share one deadline, including the response bodies.
    Source downloads() {
        long deadline = System.nanoTime() + timeout.toNanos();
        return uri -> download(uri, deadline);
    }

    private byte[] download(URI uri, long deadline) throws IOException {
        if (deadline - System.nanoTime() <= 0) {
            throw new IOException("No time left to try another image");
        }
        HttpRequest request = HttpRequest.newBuilder(uri)
                .header("Accept", "image/gif, image/webp, image/apng, image/png, image/jpeg, image/bmp")
                .header("User-Agent", "Better-UI")
                .build();
        CompletableFuture<String> refused = new CompletableFuture<>();
        CompletableFuture<HttpResponse<byte[]>> response = client.sendAsync(request, info -> new CappedBody(refusal(info), refused));
        try {
            return response.get(deadline - System.nanoTime(), TimeUnit.NANOSECONDS).body();
        } catch (TimeoutException slow) {
            throw new IOException("Took longer than " + timeout.toSeconds() + " seconds", slow);
        } catch (ExecutionException failed) {
            // Refusing cancels the exchange, and over HTTP/2 that is often the only failure reported here.
            throw new IOException(refused.getNow(failed.getCause().getMessage()), failed.getCause());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("Interrupted while downloading");
        } finally {
            response.cancel(true);
        }
    }

    @Nullable
    private static String refusal(HttpResponse.ResponseInfo info) {
        if (info.statusCode() != 200) {
            return "Status " + info.statusCode();
        }
        String type = info.headers().firstValue("Content-Type").orElse("");
        if (!type.regionMatches(true, 0, "image/", 0, 6)) {
            return "Not an image";
        }
        return info.headers().firstValueAsLong("Content-Length").orElse(0) > ChatUrls.MAX_BYTES ? "Too large" : null;
    }

    private Path file(String url) {
        // Heads follow the player's current skin, so they expire daily; the other URLs never change content.
        String key = ChatUrls.isHead(url) ? url + "#" + LocalDate.now(ZoneOffset.UTC) : url;
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
            return folder.resolve(HexFormat.of().formatHex(hash));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private void trim() throws IOException {
        List<Stored> files = new ArrayList<>();
        try (DirectoryStream<Path> paths = Files.newDirectoryStream(folder)) {
            for (Path path : paths) {
                BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class);
                if (attributes.isRegularFile()) {
                    files.add(new Stored(path, attributes.size(), attributes.lastModifiedTime()));
                }
            }
        }
        files.sort(Comparator.comparing(Stored::used).reversed());
        long kept = 0;
        for (int index = 0; index < files.size(); index++) {
            Stored file = files.get(index);
            kept += file.bytes();
            if (kept > maxBytes || index >= maxFiles) {
                Files.deleteIfExists(file.path());
            }
        }
    }

    private static final class CappedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final CompletableFuture<byte[]> body = new CompletableFuture<>();
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        @Nullable
        private final String refusal;
        private final CompletableFuture<String> refused;
        private Flow.Subscription subscription;

        CappedBody(@Nullable String refusal, CompletableFuture<String> refused) {
            this.refusal = refusal;
            this.refused = refused;
        }

        @Override
        public CompletionStage<byte[]> getBody() {
            return body;
        }

        @Override
        public void onSubscribe(Flow.Subscription subscription) {
            this.subscription = subscription;
            if (refusal == null) {
                subscription.request(Long.MAX_VALUE);
            } else {
                refuse(refusal);
            }
        }

        @Override
        public void onNext(List<ByteBuffer> buffers) {
            for (ByteBuffer buffer : buffers) {
                if (body.isDone()) {
                    return;
                }
                if (bytes.size() + buffer.remaining() > ChatUrls.MAX_BYTES) {
                    refuse("Too large");
                    return;
                }
                byte[] chunk = new byte[buffer.remaining()];
                buffer.get(chunk);
                bytes.writeBytes(chunk);
            }
        }

        @Override
        public void onError(Throwable failure) {
            body.completeExceptionally(failure);
        }

        @Override
        public void onComplete() {
            body.complete(bytes.toByteArray());
        }

        private void refuse(String reason) {
            refused.complete(reason);
            subscription.cancel();
            body.completeExceptionally(new IOException(reason));
        }
    }
}
