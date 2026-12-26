package com.senne.betterui;

import com.google.gson.JsonParseException;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.IntConsumer;

/** Reads the releases of this mod from GitHub and from nowhere else; every method blocks. */
final class GitHubReleases {
    static final String PAGE = "https://github.com/sennecools/Better-UI/releases/latest";
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final URI LATEST = URI.create("https://api.github.com/repos/sennecools/Better-UI/releases/latest");
    private static final String FILES = "https://github.com/sennecools/Better-UI/releases/download/";
    // GitHub sends every release file from one of these.
    private static final Set<String> FILE_HOSTS = Set.of("release-assets.githubusercontent.com", "objects.githubusercontent.com");
    private static final int MAX_ANSWER_BYTES = 1 << 20;
    private static final int MAX_REDIRECTS = 3;
    private static final Duration ANSWER_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration FILE_TIMEOUT = Duration.ofMinutes(3);

    private final HttpClient client;
    private final URI latest;
    private final String files;
    private final Set<String> fileHosts;

    GitHubReleases() {
        this(client().build(), LATEST, FILES, FILE_HOSTS);
    }

    GitHubReleases(HttpClient client, URI latest, String files, Set<String> fileHosts) {
        this.client = client;
        this.latest = latest;
        this.files = files;
        this.fileHosts = fileHosts;
    }

    static HttpClient.Builder client() {
        return HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER);
    }

    Release latest() throws IOException {
        HttpResponse<byte[]> response = get(latest, MAX_ANSWER_BYTES, ANSWER_TIMEOUT, received -> { });
        try {
            return Release.parse(new String(body(response), StandardCharsets.UTF_8));
        } catch (JsonParseException unusable) {
            throw new IOException("GitHub gave no usable release", unusable);
        }
    }

    byte[] download(Release release, IntConsumer received) throws IOException {
        URI uri = URI.create(files + "v" + release.version() + "/" + release.fileName());
        HttpResponse<byte[]> response = get(uri, Release.MAX_BYTES, FILE_TIMEOUT, received);
        for (int redirects = 0; response.statusCode() / 100 == 3 && redirects < MAX_REDIRECTS; redirects++) {
            uri = redirect(uri, response.headers().firstValue("Location").orElse(""));
            response = get(uri, Release.MAX_BYTES, FILE_TIMEOUT, received);
        }
        return body(response);
    }

    private URI redirect(URI from, String location) throws IOException {
        try {
            URI to = from.resolve(location);
            if (to.getRawAuthority() != null && fileHosts.contains(to.getRawAuthority())) {
                return to;
            }
            throw new IOException("Refused a redirect to " + to.getRawAuthority());
        } catch (IllegalArgumentException malformed) {
            throw new IOException("Refused a malformed redirect", malformed);
        }
    }

    private static byte[] body(HttpResponse<byte[]> response) throws IOException {
        if (response.statusCode() != 200) {
            throw new IOException("GitHub answered with HTTP " + response.statusCode());
        }
        return response.body();
    }

    // The deadline covers the whole exchange, because HttpRequest.timeout stops at the response headers.
    private HttpResponse<byte[]> get(URI uri, int limit, Duration timeout, IntConsumer received) throws IOException {
        if (!"https".equalsIgnoreCase(uri.getScheme())) {
            throw new IOException("Refused an address without https");
        }
        HttpRequest request = HttpRequest.newBuilder(uri).header("User-Agent", "Better-UI").build();
        CompletableFuture<HttpResponse<byte[]>> pending = client.sendAsync(request, info -> info.statusCode() == 200
                ? new LimitedBody(limit, received)
                : HttpResponse.BodySubscribers.replacing(new byte[0]));
        try {
            return pending.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException slow) {
            throw new IOException("No complete answer within " + timeout.toSeconds() + "s", slow);
        } catch (ExecutionException failed) {
            throw new IOException(failed.getCause().getMessage(), failed.getCause());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("Interrupted while downloading");
        } finally {
            pending.cancel(true);
        }
    }

    private static final class LimitedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final HttpResponse.BodySubscriber<byte[]> body = HttpResponse.BodySubscribers.ofByteArray();
        private final int limit;
        private final IntConsumer progress;
        private Flow.Subscription subscription;
        private long received;

        LimitedBody(int limit, IntConsumer progress) {
            this.limit = limit;
            this.progress = progress;
        }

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
            if (received > limit) {
                subscription.cancel();
                body.onError(new IOException("The answer is larger than " + limit + " bytes"));
                return;
            }
            progress.accept((int) received);
            body.onNext(buffers);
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
