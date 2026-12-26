package com.senne.betterui;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.jetbrains.annotations.Nullable;

/** Decides which remote images the client may download. */
final class ChatUrls {
    static final int MAX_BYTES = 8 * 1024 * 1024;
    private static final int MAX_LENGTH = 2048;
    private static final String DISCORD_CDN = "cdn.discordapp.com";
    private static final Set<String> MEDIA_HOSTS = Set.of(DISCORD_CDN, "media.discordapp.net");
    // The leading dot keeps lookalikes such as eviltenor.com out.
    private static final List<String> GIF_SUBDOMAINS = List.of(".tenor.com", ".giphy.com", ".klipy.com");
    private static final Set<String> PROXY_HOSTS = Set.of("images-ext-1.discordapp.net", "images-ext-2.discordapp.net");
    private static final String PROXY_PATH = "/external/";
    private static final Pattern AVATAR_PATH = Pattern.compile("/avatars/\\d{1,20}/(a_)?[0-9a-f]{32}\\.(png|gif|webp|jpg)|/embed/avatars/[0-5]\\.png");
    private static final Pattern EMOTE_PATH = Pattern.compile("/emojis/\\d{1,20}\\.(png|gif)");
    private static final Pattern IMAGE_PATH = Pattern.compile(".+\\.(png|gif|jpe?g|webp)", Pattern.CASE_INSENSITIVE);
    private static final Pattern USERNAME = Pattern.compile("\\w{1,16}");
    private static final Pattern HEAD = Pattern.compile("https://mc-heads\\.net/avatar/\\w{1,16}/32\\.png");

    private ChatUrls() {
    }

    static boolean media(@Nullable String url) {
        return trusted(url) != null;
    }

    /** Media that is an image by its name, so it may be downloaded without anyone hovering or clicking the link. */
    static boolean image(@Nullable String url) {
        URI uri = trusted(url);
        return uri != null && IMAGE_PATH.matcher(uri.getRawPath()).matches();
    }

    static boolean avatar(@Nullable String url) {
        URI uri = trusted(url);
        return uri != null && onDiscordCdn(uri) && AVATAR_PATH.matcher(uri.getRawPath()).matches();
    }

    static boolean emote(@Nullable String url) {
        URI uri = trusted(url);
        return uri != null && onDiscordCdn(uri) && uri.getRawQuery() == null && EMOTE_PATH.matcher(uri.getRawPath()).matches();
    }

    /** The URL of a player's head, or null when the name is not a valid Minecraft username. */
    @Nullable
    static String head(String username) {
        return USERNAME.matcher(username).matches() ? "https://mc-heads.net/avatar/" + username + "/32.png" : null;
    }

    static boolean isHead(@Nullable String url) {
        return url != null && HEAD.matcher(url).matches();
    }

    private static boolean onDiscordCdn(URI uri) {
        return DISCORD_CDN.equalsIgnoreCase(uri.getHost());
    }

    @Nullable
    private static URI trusted(@Nullable String url) {
        if (url == null || url.length() > MAX_LENGTH) {
            return null;
        }
        URI uri;
        try {
            uri = new URI(url);
        } catch (URISyntaxException malformed) {
            return null;
        }
        boolean trusted = "https".equalsIgnoreCase(uri.getScheme())
                && onMediaHost(uri)
                && uri.toASCIIString().equals(url)
                && uri.getPath().length() > 1
                && !hasDotSegment(uri.getPath());
        return trusted ? uri : null;
    }

    private static boolean onMediaHost(URI uri) {
        String host = uri.getHost();
        // Comparing with the whole authority rules out user info and explicit ports.
        if (host == null || !host.equals(uri.getRawAuthority())) {
            return false;
        }
        String name = host.toLowerCase(Locale.ROOT);
        return MEDIA_HOSTS.contains(name)
                || GIF_SUBDOMAINS.stream().anyMatch(name::endsWith)
                || PROXY_HOSTS.contains(name) && uri.getRawPath().startsWith(PROXY_PATH);
    }

    private static boolean hasDotSegment(String decodedPath) {
        for (String segment : decodedPath.split("[/\\\\]")) {
            if (segment.equals(".") || segment.equals("..")) {
                return true;
            }
        }
        return false;
    }
}
