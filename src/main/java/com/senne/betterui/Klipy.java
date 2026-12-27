package com.senne.betterui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import net.minecraft.SharedConstants;
import org.jetbrains.annotations.Nullable;

/** Builds the requests to Klipy and reads its answers. Its exceptions quote no input, because that may hold the app key. */
final class Klipy {
    static final int PER_PAGE = 24;
    private static final String PROVIDER = "klipy";
    private static final String API = "https://api.klipy.com/api/v1/";
    // Has no dot, slash or percent sign, so an app key cannot change the path of a request.
    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9_-]{1,128}");
    // A larger GIF takes too long to appear in the chat.
    private static final int QUICK_BYTES = 3 * 1024 * 1024;
    private static final List<Rendition> PREVIEWS = List.of(
            new Rendition("xs", "webp"), new Rendition("sm", "webp"),
            new Rendition("xs", "gif"), new Rendition("sm", "gif"),
            new Rendition("md", "webp"), new Rendition("md", "gif"),
            new Rendition("hd", "webp"), new Rendition("hd", "gif"));
    // Any GIF goes before WebP, because Discord animates it too.
    private static final List<Rendition> SENT = List.of(
            new Rendition("md", "gif", QUICK_BYTES), new Rendition("sm", "gif"),
            new Rendition("md", "gif"), new Rendition("hd", "gif"), new Rendition("xs", "gif"),
            new Rendition("md", "webp"), new Rendition("sm", "webp"),
            new Rendition("hd", "webp"), new Rendition("xs", "webp"));

    private Klipy() {
    }

    /** Every result in Klipy's order, with an empty preview URL or URL where there is nothing to draw or to send. */
    record Page(List<ExpressionCatalog.Gif> gifs, boolean hasNext) {
        Page {
            gifs = List.copyOf(gifs);
        }
    }

    private record Rendition(String size, String format, int maxBytes) {
        Rendition(String size, String format) {
            this(size, format, ChatUrls.MAX_BYTES);
        }
    }

    /** The app key in the server's answer, or null when it offers no Klipy or a key that cannot be used. */
    @Nullable
    static String appKey(String json) {
        JsonObject source = object(json);
        String key = EmoteCatalog.string(source, "appKey");
        return PROVIDER.equals(EmoteCatalog.string(source, "provider")) && isToken(key) ? key : null;
    }

    /** The address of a page, counted from 1, of a search or of the trending GIFs when the query is blank. */
    static URI uri(String appKey, String query, int page) {
        if (!isToken(appKey)) {
            throw new IllegalArgumentException("The Klipy app key is not valid");
        }
        if (page < 1) {
            throw new IllegalArgumentException("Klipy has no page " + page);
        }
        String text = query.strip();
        String search = text.isEmpty() ? "" : "&q=" + URLEncoder.encode(text, StandardCharsets.UTF_8).replace("+", "%20");
        return URI.create(API + appKey + "/gifs/" + (text.isEmpty() ? "trending" : "search")
                + "?page=" + page + "&per_page=" + PER_PAGE + search + "&content_filter=high&format_filter=gif,webp");
    }

    static Page page(String json) {
        JsonObject root = object(json);
        JsonElement data = root.get("data");
        if (!isTrue(root.get("result")) || !(member(data, "data") instanceof JsonArray items)) {
            throw new JsonParseException("Expected a page of GIFs from Klipy");
        }
        JsonElement hasNext = member(data, "has_next");
        if (!isBoolean(hasNext)) {
            throw new JsonParseException("Expected Klipy to tell whether there is a next page");
        }
        List<ExpressionCatalog.Gif> gifs = new ArrayList<>();
        items.forEach(item -> gifs.add(gif(item)));
        return new Page(gifs, hasNext.getAsBoolean());
    }

    // Klipy wants its results shown complete, so an item that cannot be used still takes its place.
    private static ExpressionCatalog.Gif gif(JsonElement item) {
        String id = id(member(item, "id"));
        String title = EmoteCatalog.string(item, "title");
        JsonElement file = member(item, "file");
        // Favorites are kept by id, so a GIF without one is not offered.
        String url = id.isEmpty() ? "" : first(file, SENT, Klipy::sendable);
        return new ExpressionCatalog.Gif(id, title == null ? "" : title, first(file, PREVIEWS, Klipy::picture), url);
    }

    private static String id(@Nullable JsonElement value) {
        if (value == null || !value.isJsonPrimitive() || value.getAsJsonPrimitive().isBoolean()) {
            return "";
        }
        String id = value.getAsString();
        return isToken(id) ? id : "";
    }

    private static String first(@Nullable JsonElement file, List<Rendition> preferred, Predicate<String> allowed) {
        for (Rendition rendition : preferred) {
            JsonElement media = member(member(file, rendition.size()), rendition.format());
            String url = EmoteCatalog.string(media, "url");
            if (fits(member(media, "size"), rendition.maxBytes()) && allowed.test(url)) {
                return url;
            }
        }
        return "";
    }

    private static boolean picture(@Nullable String url) {
        return ChatUrls.klipy(url) && ChatUrls.image(url);
    }

    private static boolean sendable(@Nullable String url) {
        return picture(url) && url.length() <= SharedConstants.MAX_CHAT_LENGTH;
    }

    private static boolean fits(@Nullable JsonElement size, int maxBytes) {
        if (size == null || !size.isJsonPrimitive() || !size.getAsJsonPrimitive().isNumber()) {
            return false;
        }
        try {
            int bytes = Integer.parseInt(size.getAsString());
            return bytes > 0 && bytes <= maxBytes;
        } catch (NumberFormatException outOfRange) {
            return false;
        }
    }

    private static boolean isToken(@Nullable String text) {
        return text != null && TOKEN.matcher(text).matches();
    }

    private static boolean isTrue(@Nullable JsonElement value) {
        return isBoolean(value) && value.getAsBoolean();
    }

    private static boolean isBoolean(@Nullable JsonElement value) {
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean();
    }

    @Nullable
    private static JsonElement member(@Nullable JsonElement parent, String key) {
        return parent instanceof JsonObject object ? object.get(key) : null;
    }

    private static JsonObject object(String json) {
        JsonElement root;
        try {
            root = JsonParser.parseString(json);
        } catch (JsonParseException malformed) {
            // The original is left out on purpose: its message can quote a part of the answer.
            throw new JsonParseException("Expected valid JSON");
        }
        if (!root.isJsonObject()) {
            throw new JsonParseException("Expected a JSON object");
        }
        return root.getAsJsonObject();
    }
}
