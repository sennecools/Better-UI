package com.senne.betterui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.senne.betterui.ExpressionCatalog.Gif;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.List;
import net.minecraft.SharedConstants;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KlipyTest {
    private static final String KEY = "Example_App-Key0123456789";
    private static final String BASE = "https://api.klipy.com/api/v1/" + KEY + "/gifs/";
    private static final String FILTERS = "&content_filter=high&format_filter=gif,webp";
    private static final String MEDIA = "https://static.klipy.com/ii/935d7ab9d8c6202580a668421940ec81/14/af/";
    private static final String USUAL = "md.gif=1400000 sm.webp=100000";
    private static final Gif USUAL_GIF = new Gif("123", "Test", MEDIA + "sm.webp", MEDIA + "md.gif");

    @Test
    void readsTheAppKey() {
        assertEquals(KEY, Klipy.appKey("{\"provider\":\"klipy\",\"appKey\":\"" + KEY + "\"}"));
        assertEquals("a".repeat(128), Klipy.appKey(source("a".repeat(128))));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"provider\":null}",
            "{\"provider\":\"klipy\"}",
            "{\"provider\":\"klipy\",\"appKey\":null}",
            "{\"provider\":\"klipy\",\"appKey\":123}",
            "{\"provider\":\"klipy\",\"appKey\":[\"abc\"]}",
            "{\"provider\":null,\"appKey\":\"abc\"}",
            "{\"provider\":\"KLIPY\",\"appKey\":\"abc\"}",
            "{\"provider\":\"giphy\",\"appKey\":\"abc\"}",
            "{\"provider\":[\"klipy\"],\"appKey\":\"abc\"}",
            "{\"appKey\":\"abc\"}"
    })
    void hasNoAppKeyWithoutKlipy(String json) {
        assertNull(Klipy.appKey(json));
    }

    @ParameterizedTest
    @MethodSource("hostileKeys")
    void refusesAnAppKeyThatCouldChangeTheRequest(String key) {
        assertNull(Klipy.appKey(source(key)));
        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class, () -> Klipy.uri(key, "cat", 1));
        assertEquals("The Klipy app key is not valid", refused.getMessage());
        assertNull(refused.getCause());
    }

    static List<String> hostileKeys() {
        return List.of("", " ", ".", "..", "../../v2", "a/b", "a\\b", "a%2Fb", "a?b", "a#b", "a&b=c", "a b", "a:b", "a.b",
                "user@evil.example", "abc\n", "a\r\nHost: evil.example", "ключ", "a".repeat(129));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "null",
            "[]",
            KEY,
            "\"" + KEY + "\"",
            "[\"" + KEY + "\"]",
            "{\"provider\":\"klipy\",\"appKey\":\"" + KEY,
            "{\"" + KEY + "\":}",
            "{\"" + KEY + "\":{\"a\" \"b\"}}"
    })
    void malformedAnswersFailWithoutQuotingTheAppKey(String json) {
        assertHidesKey(assertThrows(JsonParseException.class, () -> Klipy.appKey(json)));
        assertHidesKey(assertThrows(JsonParseException.class, () -> Klipy.page(json)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "\t\n"})
    void aBlankQueryAsksForTheTrendingGifs(String query) {
        assertEquals(BASE + "trending?page=1&per_page=24" + FILTERS, Klipy.uri(KEY, query, 1).toString());
    }

    @ParameterizedTest
    @CsvSource({
            "cat, cat",
            "' happy cat ', happy%20cat",
            "a+b, a%2Bb",
            "100%, 100%25",
            "a&page=9#x/../?y=;z, a%26page%3D9%23x%2F..%2F%3Fy%3D%3Bz",
            "café, caf%C3%A9",
            "🐱, %F0%9F%90%B1"
    })
    void aQueryIsSearchedAsOneParameter(String query, String encoded) {
        assertEquals(BASE + "search?page=1&per_page=24&q=" + encoded + FILTERS, Klipy.uri(KEY, query, 1).toString());
    }

    @Test
    void asksForTheGivenPage() {
        assertEquals(BASE + "trending?page=2&per_page=24" + FILTERS, Klipy.uri(KEY, "", 2).toString());
        assertEquals(BASE + "search?page=17&per_page=24&q=cat" + FILTERS, Klipy.uri(KEY, "cat", 17).toString());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, Integer.MIN_VALUE})
    void refusesAPageBeforeTheFirst(int page) {
        assertHidesKey(assertThrows(IllegalArgumentException.class, () -> Klipy.uri(KEY, "cat", page)));
    }

    // The example from Klipy's documentation, with the "meta" that its server adds.
    @Test
    void readsADocumentedAnswer() {
        Klipy.Page page = Klipy.page("""
                {"result":true,"data":{"data":[{
                  "id":8041071659142944,"slug":"hello-hi-662","title":"Hello","type":"gif","tags":["hello"],
                  "blur_preview":"data:image/jpeg;base64,/9j/",
                  "file":{
                    "hd":{"gif":{"url":"https://static.klipy.com/ii/935d7ab9d8c6202580a668421940ec81/14/af/um0L4dFH.gif","width":498,"height":498,"size":4001918},
                          "webp":{"url":"https://static.klipy.com/ii/935d7ab9d8c6202580a668421940ec81/14/af/eUbp2uNc.webp","width":498,"height":498,"size":285228},
                          "jpg":{"url":"https://static.klipy.com/ii/935d7ab9d8c6202580a668421940ec81/14/af/LyWpim71.jpg","width":498,"height":498,"size":19255},
                          "mp4":{"url":"https://static.klipy.com/ii/935d7ab9d8c6202580a668421940ec81/14/af/MCCBoQlZ.mp4","width":498,"height":498,"size":119294},
                          "webm":{"url":"https://static.klipy.com/ii/935d7ab9d8c6202580a668421940ec81/14/af/KkjHgST0WkvqPhrQBEj.webm","width":498,"height":498,"size":79936}},
                    "md":{"gif":{"url":"https://static.klipy.com/ii/935d7ab9d8c6202580a668421940ec81/14/af/8GCrVAB7.gif","width":498,"height":498,"size":3721260},
                          "webp":{"url":"https://static.klipy.com/ii/935d7ab9d8c6202580a668421940ec81/14/af/JUYsGsrc.webp","width":498,"height":498,"size":643490},
                          "jpg":{"url":"https://static.klipy.com/ii/935d7ab9d8c6202580a668421940ec81/14/af/UsX8Vqtm.jpg","width":498,"height":498,"size":20086},
                          "mp4":{"url":"https://static.klipy.com/ii/935d7ab9d8c6202580a668421940ec81/14/af/V6da8Awi.mp4","width":498,"height":498,"size":119294},
                          "webm":{"url":"https://static.klipy.com/ii/935d7ab9d8c6202580a668421940ec81/14/af/KYvHAODcgRYMmD.webm","width":498,"height":498,"size":79936}},
                    "sm":{"gif":{"url":"https://static.klipy.com/ii/935d7ab9d8c6202580a668421940ec81/14/af/y6iepZM7.gif","width":220,"height":220,"size":314884},
                          "webp":{"url":"https://static.klipy.com/ii/935d7ab9d8c6202580a668421940ec81/14/af/SE72470w.webp","width":220,"height":220,"size":80118},
                          "jpg":{"url":"https://static.klipy.com/ii/935d7ab9d8c6202580a668421940ec81/14/af/uvntdY4w.jpg","width":220,"height":220,"size":8560},
                          "mp4":{"url":"https://static.klipy.com/ii/935d7ab9d8c6202580a668421940ec81/14/af/3c2Tqd1S.mp4","width":320,"height":320,"size":49565},
                          "webm":{"url":"https://static.klipy.com/ii/935d7ab9d8c6202580a668421940ec81/14/af/E4zwjSqD1BNoXKAEm1UE.webm","width":320,"height":320,"size":48827}},
                    "xs":{"gif":{"url":"https://static.klipy.com/ii/935d7ab9d8c6202580a668421940ec81/14/af/A4bPjSsj.gif","width":90,"height":90,"size":71468},
                          "webp":{"url":"https://static.klipy.com/ii/935d7ab9d8c6202580a668421940ec81/14/af/Sp4pln3Z.webp","width":90,"height":90,"size":25340},
                          "jpg":{"url":"https://static.klipy.com/ii/935d7ab9d8c6202580a668421940ec81/14/af/cGfi4U83.jpg","width":90,"height":90,"size":2949},
                          "mp4":{"url":"https://static.klipy.com/ii/935d7ab9d8c6202580a668421940ec81/14/af/La0HaAzw.mp4","width":150,"height":150,"size":20257},
                          "webm":{"url":"https://static.klipy.com/ii/935d7ab9d8c6202580a668421940ec81/14/af/45Vik66JyFsr7B6NrYM.webm","width":150,"height":150,"size":38333}}
                  }}],"current_page":1,"per_page":24,"has_next":true,"meta":{"item_min_width":50}}}
                """);
        Gif hello = new Gif("8041071659142944", "Hello", MEDIA + "Sp4pln3Z.webp", MEDIA + "y6iepZM7.gif");
        assertEquals(new Klipy.Page(List.of(hello), true), page);
    }

    @ParameterizedTest
    @CsvSource({
            "hd.gif=4001918 hd.webp=900000 md.gif=1400000 md.webp=400000 sm.gif=300000 sm.webp=100000 xs.gif=90000 xs.webp=35000, xs.webp, md.gif",
            "md.gif=3145728 sm.gif=300000 sm.webp=100000, sm.webp, md.gif",
            "md.gif=3145729 sm.gif=300000 sm.webp=100000, sm.webp, sm.gif",
            "hd.gif=16000000 md.gif=9400000 sm.gif=8388608 xs.gif=90000, xs.gif, sm.gif",
            "hd.gif=8000000 md.gif=8388608 xs.gif=90000, xs.gif, md.gif",
            "hd.gif=8388608 md.gif=8388609 sm.gif=8388609 xs.gif=90000, xs.gif, hd.gif",
            "hd.gif=16000000 md.gif=8388609 sm.gif=8388609 xs.gif=90000 md.webp=400000, xs.gif, xs.gif",
            "hd.gif=4001918 sm.gif=300000, sm.gif, sm.gif",
            "md.gif=9400000 md.webp=400000 sm.webp=100000, sm.webp, md.webp",
            "md.gif=1400000 md.webp=400000, md.webp, md.gif",
            "xs.webp=8388609 sm.webp=100000, sm.webp, sm.webp",
            "hd.gif=4001918, hd.gif, hd.gif",
            "xs.webp=35000, xs.webp, xs.webp",
            "hd.gif=16000000 md.gif=8388609, '', ''",
            "sm.jpg=9000 sm.mp4=9000 sm.webm=9000 xl.gif=9000, '', ''",
            "'', '', ''"
    })
    void picksASmallPreviewAndAGifThatLoadsFast(String renditions, String preview, String sent) {
        assertEquals(new Gif("123", "Test", address(preview), address(sent)), only(item(renditions)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "8388609", "2147483648", "99999999999999999999", "1e999999999", "1.5", "\"1000\"", "true", "null", "{}", "[1000]"})
    void skipsARenditionWithoutAUsableSize(String size) {
        JsonObject item = item(USUAL + " sm.gif=300000 xs.webp=35000");
        rendition(item, "md", "gif").add("size", JsonParser.parseString(size));
        rendition(item, "xs", "webp").add("size", JsonParser.parseString(size));
        assertEquals(new Gif("123", "Test", MEDIA + "sm.webp", MEDIA + "sm.gif"), only(item));
    }

    @Test
    void skipsARenditionThatDoesNotTellItsSize() {
        JsonObject item = item(USUAL);
        rendition(item, "md", "gif").remove("size");
        assertEquals(new Gif("123", "Test", MEDIA + "sm.webp", MEDIA + "sm.webp"), only(item));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "a.gif",
            "//static.klipy.com/a.gif",
            "http://static.klipy.com/a.gif",
            "file:///a.gif",
            "https://klipy.com/a.gif",
            "https://evilklipy.com/a.gif",
            "https://static.klipy.com.evil.example/a.gif",
            "https://user@static.klipy.com/a.gif",
            "https://static.klipy.com:8443/a.gif",
            "https://static.klipy.com/../a.gif",
            "https://static.klipy.com/%2e%2e/a.gif",
            "https://static.klipy.com/a b.gif",
            "https://static.klipy.com/a.gif\n/op me",
            "https://static.klipy.com/",
            "https://static.klipy.com/a.mp4",
            "https://static.klipy.com/a?b=.gif",
            "https://media.tenor.com/a.gif",
            "https://cdn.discordapp.com/attachments/1/2/a.gif"
    })
    void keepsAnItemWithAnUnsafeAddressButNeitherDrawsNorSendsIt(String url) {
        JsonObject item = item(USUAL);
        rendition(item, "md", "gif").addProperty("url", url);
        rendition(item, "sm", "webp").addProperty("url", url);
        assertEquals(List.of(USUAL_GIF, new Gif("123", "Test", "", ""), USUAL_GIF), gifs(item(USUAL), item, item(USUAL)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "1", "true", "{}", "[\"https://static.klipy.com/a.gif\"]"})
    void skipsAnAddressThatIsNotText(String url) {
        JsonObject item = item(USUAL + " sm.gif=300000");
        rendition(item, "md", "gif").add("url", JsonParser.parseString(url));
        assertEquals(new Gif("123", "Test", MEDIA + "sm.webp", MEDIA + "sm.gif"), only(item));
    }

    @Test
    void sendsOnlyAnAddressThatFitsInAChatMessage() {
        String longest = MEDIA + "a".repeat(SharedConstants.MAX_CHAT_LENGTH - MEDIA.length() - 4) + ".gif";
        JsonObject item = item("md.gif=1400000");
        rendition(item, "md", "gif").addProperty("url", longest);
        assertEquals(new Gif("123", "Test", longest, longest), only(item));

        String tooLong = longest.replace(".gif", "a.gif");
        rendition(item, "md", "gif").addProperty("url", tooLong);
        assertEquals(new Gif("123", "Test", tooLong, ""), only(item));

        JsonObject withSmaller = item("md.gif=1400000 sm.gif=300000");
        rendition(withSmaller, "md", "gif").addProperty("url", tooLong);
        assertEquals(new Gif("123", "Test", MEDIA + "sm.gif", MEDIA + "sm.gif"), only(withSmaller));
    }

    @Test
    void leavesTheAddressAsKlipyGaveIt() {
        String url = "https://static.klipy.com/ii/A%20b/c.GIF?x=1&y=%2F";
        JsonObject item = item("md.gif=1400000");
        rendition(item, "md", "gif").addProperty("url", url);
        assertEquals(new Gif("123", "Test", url, url), only(item));
    }

    @Test
    void keepsEveryResultInItsPlace() {
        JsonArray items = new JsonArray();
        for (String id : List.of("9", "2", "9")) {
            JsonObject item = item(USUAL);
            item.add("id", JsonParser.parseString(id));
            items.add(item);
        }
        items.add(item(""));
        for (String odd : List.of("null", "7", "\"text\"", "[]", "{}", "{\"id\":5,\"file\":[]}", "{\"id\":6,\"file\":{\"md\":7,\"sm\":{\"webp\":[]}}}")) {
            items.add(JsonParser.parseString(odd));
        }
        items.add(item(USUAL));

        Gif nothing = new Gif("", "", "", "");
        assertEquals(List.of(
                new Gif("9", "Test", USUAL_GIF.previewUrl(), USUAL_GIF.url()),
                new Gif("2", "Test", USUAL_GIF.previewUrl(), USUAL_GIF.url()),
                new Gif("9", "Test", USUAL_GIF.previewUrl(), USUAL_GIF.url()),
                new Gif("123", "Test", "", ""),
                nothing, nothing, nothing, nothing, nothing,
                new Gif("5", "", "", ""),
                new Gif("6", "", "", ""),
                USUAL_GIF), Klipy.page(answer(items, "true")).gifs());
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "8041071659142944", "9007199254740993", "9999999999999999", "99999999999999999999", "hello-hi_662"})
    void keepsTheIdExactly(String id) {
        JsonObject item = item(USUAL);
        item.add("id", JsonParser.parseString(id));
        assertEquals(new Gif(id, "Test", USUAL_GIF.previewUrl(), USUAL_GIF.url()), only(item));
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "true", "{}", "[1]", "1.5", "\"\"", "\" \"", "\"../a\"", "\"a\\nb\"", "\"a\\u0000\""})
    void drawsButDoesNotSendAnItemWithoutAUsableId(String id) {
        JsonObject item = item(USUAL);
        item.add("id", JsonParser.parseString(id));
        assertEquals(new Gif("", "Test", USUAL_GIF.previewUrl(), ""), only(item));
        item.addProperty("id", "a".repeat(129));
        assertEquals(new Gif("", "Test", USUAL_GIF.previewUrl(), ""), only(item));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "\"A \\\"cat\\\" & 🐱\" | A \"cat\" & 🐱",
            "\"\"               | ``",
            "null               | ``",
            "5                  | ``",
            "[\"Cat\"]          | ``"
    })
    void readsATitleOnlyWhenItIsText(String title, String expected) {
        JsonObject item = item(USUAL);
        item.add("title", JsonParser.parseString(title));
        assertEquals(new Gif("123", expected, USUAL_GIF.previewUrl(), USUAL_GIF.url()), only(item));
    }

    @Test
    void tellsWhetherThereIsANextPage() {
        JsonArray items = new JsonArray();
        assertEquals(new Klipy.Page(List.of(), false), Klipy.page(answer(items, "false")));
        assertEquals(new Klipy.Page(List.of(), true), Klipy.page(answer(items, "true")));
        items.add(item(USUAL));
        assertEquals(new Klipy.Page(List.of(USUAL_GIF), false), Klipy.page(answer(items, "false")));
        assertTrue(Klipy.page(answer(items, "true")).hasNext());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"result\":true}",
            "{\"result\":true,\"data\":null}",
            "{\"result\":true,\"data\":[]}",
            "{\"result\":true,\"data\":{\"has_next\":false}}",
            "{\"result\":true,\"data\":{\"data\":null,\"has_next\":false}}",
            "{\"result\":true,\"data\":{\"data\":{},\"has_next\":false}}",
            "{\"result\":true,\"data\":{\"data\":[]}}",
            "{\"result\":true,\"data\":{\"data\":[],\"has_next\":null}}",
            "{\"result\":true,\"data\":{\"data\":[],\"has_next\":1}}",
            "{\"result\":true,\"data\":{\"data\":[],\"has_next\":\"true\"}}",
            "{\"data\":{\"data\":[],\"has_next\":false}}",
            "{\"result\":\"true\",\"data\":{\"data\":[],\"has_next\":false}}",
            "{\"result\":false,\"data\":{\"data\":[],\"has_next\":false}}",
            "{\"result\":false,\"errors\":{\"message\":[\"Unknown key " + KEY + "\"]}}"
    })
    void refusesAnAnswerThatIsNotAPage(String json) {
        assertHidesKey(assertThrows(JsonParseException.class, () -> Klipy.page(json)));
    }

    private static void assertHidesKey(Throwable failure) {
        StringWriter trace = new StringWriter();
        failure.printStackTrace(new PrintWriter(trace, true));
        assertFalse(trace.toString().contains(KEY), "The failure quotes the app key");
    }

    private static String source(String key) {
        JsonObject source = new JsonObject();
        source.addProperty("provider", "klipy");
        source.addProperty("appKey", key);
        return source.toString();
    }

    private static String address(String rendition) {
        return rendition.isEmpty() ? "" : MEDIA + rendition;
    }

    /** An item with renditions such as {@code md.gif=1400000}, where the number is the size in bytes. */
    private static JsonObject item(String renditions) {
        JsonObject file = new JsonObject();
        for (String rendition : renditions.isEmpty() ? new String[0] : renditions.split(" ")) {
            String[] parts = rendition.split("[.=]");
            JsonObject media = new JsonObject();
            media.addProperty("url", MEDIA + parts[0] + "." + parts[1]);
            media.addProperty("width", 220);
            media.addProperty("height", 220);
            media.addProperty("size", Integer.parseInt(parts[2]));
            if (!file.has(parts[0])) {
                file.add(parts[0], new JsonObject());
            }
            file.getAsJsonObject(parts[0]).add(parts[1], media);
        }
        JsonObject item = new JsonObject();
        item.addProperty("id", 123);
        item.addProperty("slug", "example");
        item.addProperty("title", "Test");
        item.add("file", file);
        return item;
    }

    private static JsonObject rendition(JsonObject item, String size, String format) {
        return item.getAsJsonObject("file").getAsJsonObject(size).getAsJsonObject(format);
    }

    private static Gif only(JsonObject item) {
        List<Gif> gifs = gifs(item);
        assertEquals(1, gifs.size());
        return gifs.getFirst();
    }

    private static List<Gif> gifs(JsonObject... items) {
        JsonArray list = new JsonArray();
        for (JsonElement item : items) {
            list.add(item);
        }
        return Klipy.page(answer(list, "true")).gifs();
    }

    private static String answer(JsonArray items, String hasNext) {
        return "{\"result\":true,\"data\":{\"data\":" + items + ",\"current_page\":1,\"per_page\":24,\"has_next\":" + hasNext + "}}";
    }
}
