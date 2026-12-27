package com.senne.betterui;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.Nullable;

/** Decides which remote images the client may download. */
final class ChatUrls {
    static final int MAX_BYTES = 8 * 1024 * 1024;
    private static final int MAX_LENGTH = 2048;
    private static final String DISCORD_CDN = "cdn.discordapp.com";
    private static final String DISCORD_MEDIA = "media.discordapp.net";
    private static final Set<String> DISCORD_HOSTS = Set.of(DISCORD_CDN, DISCORD_MEDIA);
    // The leading dot keeps lookalikes such as eviltenor.com out.
    private static final String KLIPY_SUBDOMAIN = ".klipy.com";
    private static final List<String> GIF_SUBDOMAINS = List.of(".tenor.com", ".giphy.com", KLIPY_SUBDOMAIN);
    private static final Set<String> PROXY_HOSTS = Set.of("images-ext-1.discordapp.net", "images-ext-2.discordapp.net");
    private static final String PROXY_PATH = "/external/";
    private static final Pattern AVATAR_PATH = Pattern.compile("/avatars/\\d{1,20}/(a_)?[0-9a-f]{32}\\.(png|gif|webp|jpg)|/embed/avatars/[0-5]\\.png");
    private static final Pattern EMOTE_PATH = Pattern.compile("/emojis/\\d{1,20}\\.(png|gif)");
    private static final Pattern IMAGE_PATH = Pattern.compile(".+\\.(png|gif|jpe?g|webp)", Pattern.CASE_INSENSITIVE);
    // The lookahead refuses file names that hide a slash, a backslash or a control character.
    private static final String ATTACHMENT = "/attachments/\\d{1,20}/\\d{1,20}/(?![^/]*%(?i:[01][0-9a-f]|2f|5c|7f))[^/]+\\.";
    private static final Pattern PICTURE_PATH = Pattern.compile(ATTACHMENT + "(?i:a?png|gif|jpe?g|jfif|webp|bmp|tiff?|avif|hei[cf])");
    private static final Pattern VIDEO_PATH = Pattern.compile(ATTACHMENT + "(?i:mp4|m4v|webm|mov)");
    private static final Pattern STICKER_PATH = Pattern.compile("/stickers/\\d{1,20}\\.(a?png|gif)");
    // Includes png, because an animated PNG usually has that name too.
    private static final Pattern ANIMATED_PATH = Pattern.compile(".+\\.(?i:a?png|gif|webp|avif)");
    private static final Pattern SIGNATURE = Pattern.compile("(ex|is|hm)=[0-9a-fA-F]+");
    private static final Pattern LENGTH = Pattern.compile("[1-9]\\d{0,4}");
    private static final int COPY_SIDE = 512;
    private static final Pattern USERNAME = Pattern.compile("\\w{1,16}");
    private static final Pattern HEAD = Pattern.compile("https://mc-heads\\.net/avatar/\\w{1,16}/32\\.png");

    /** The size in pixels that the URL of an attachment gives for the original. */
    record Dimensions(int width, int height) {
        private Dimensions within(int side) {
            double scale = Math.min(1, (double) side / Math.max(width, height));
            return new Dimensions(scaled(width, scale), scaled(height, scale));
        }

        private static int scaled(int length, double scale) {
            return Math.max(1, (int) Math.round(length * scale));
        }
    }

    private ChatUrls() {
    }

    static boolean media(@Nullable String url) {
        return trusted(url) != null;
    }

    /** Media that has a picture by its name, so it may be downloaded without anyone hovering or clicking the link. */
    static boolean image(@Nullable String url) {
        URI uri = trusted(url);
        return uri != null && (IMAGE_PATH.matcher(uri.getRawPath()).matches()
                || attachment(uri)
                || onDiscord(uri) && STICKER_PATH.matcher(uri.getRawPath()).matches());
    }

    /** A video attachment on Discord, of which only a still picture can be drawn. */
    static boolean video(@Nullable String url) {
        URI uri = trusted(url);
        return uri != null && onDiscord(uri) && VIDEO_PATH.matcher(uri.getRawPath()).matches();
    }

    static boolean klipy(@Nullable String url) {
        URI uri = trusted(url);
        return uri != null && host(uri).endsWith(KLIPY_SUBDOMAIN);
    }

    /** The size of an attachment's original, or null when the URL does not give exactly one usable width and height. */
    @Nullable
    static Dimensions dimensions(@Nullable String url) {
        URI uri = trusted(url);
        if (uri == null || !attachment(uri)) {
            return null;
        }
        int width = length(uri, "width=");
        int height = length(uri, "height=");
        return width > 0 && height > 0 ? new Dimensions(width, height) : null;
    }

    /** The URL of Discord's small WebP copy of an attachment, unsized when its size is unknown, or null for any other URL. */
    @Nullable
    static String copy(@Nullable String url) {
        Dimensions original = dimensions(url);
        if (original == null) {
            return unsizedCopy(url);
        }
        // Discord stretches a copy to exactly this size, and refuses one that is larger than the original.
        Dimensions small = original.within(COPY_SIDE);
        return copy(url, "&width=" + small.width() + "&height=" + small.height());
    }

    /** The URL of Discord's WebP copy of an attachment in its original size, or null for any other URL. */
    @Nullable
    static String unsizedCopy(@Nullable String url) {
        return copy(url, "");
    }

    @Nullable
    private static String copy(@Nullable String url, String size) {
        URI uri = trusted(url);
        if (uri == null || !attachment(uri)) {
            return null;
        }
        String path = uri.getRawPath();
        String animated = ANIMATED_PATH.matcher(path).matches() ? "&animated=true" : "";
        return "https://" + DISCORD_MEDIA + path + "?" + signature(uri) + "format=webp" + size + animated;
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

    // Drops every other parameter, so a size or format in the original cannot contradict the one of the copy.
    private static String signature(URI uri) {
        Map<String, String> parameters = new LinkedHashMap<>();
        Matcher matcher = SIGNATURE.matcher("");
        for (String parameter : parameters(uri)) {
            if (matcher.reset(parameter).matches()) {
                parameters.putIfAbsent(matcher.group(1), parameter + "&");
            }
        }
        return String.join("", parameters.values());
    }

    private static int length(URI uri, String prefix) {
        List<String> values = Arrays.stream(parameters(uri)).filter(parameter -> parameter.startsWith(prefix)).toList();
        String value = values.size() == 1 ? values.getFirst().substring(prefix.length()) : "";
        return LENGTH.matcher(value).matches() ? Integer.parseInt(value) : 0;
    }

    private static String[] parameters(URI uri) {
        String query = uri.getRawQuery();
        return query == null ? new String[0] : query.split("&");
    }

    private static boolean attachment(URI uri) {
        String path = uri.getRawPath();
        return onDiscord(uri) && (PICTURE_PATH.matcher(path).matches() || VIDEO_PATH.matcher(path).matches());
    }

    private static boolean onDiscord(URI uri) {
        return DISCORD_HOSTS.contains(host(uri));
    }

    private static boolean onDiscordCdn(URI uri) {
        return DISCORD_CDN.equals(host(uri));
    }

    private static String host(URI uri) {
        return uri.getHost().toLowerCase(Locale.ROOT);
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
        String name = host(uri);
        return DISCORD_HOSTS.contains(name)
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
