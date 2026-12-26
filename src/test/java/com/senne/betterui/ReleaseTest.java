package com.senne.betterui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ReleaseTest {
    private static final String SHA = "67416413e9bc60c3446225a90d260e2b510d0319387d92f16e84707731fe9806";
    private static final String NAME = "betterui-neoforge-1.21.1-3.3.1.jar";

    static String json(String version, int size, String sha256) {
        return """
                {"tag_name":"v%1$s","draft":false,"prerelease":false,"body":"Notes","assets":[
                 {"name":"betterui-neoforge-1.21.1-%1$s-sources.jar","digest":"sha256:%3$s","size":5},
                 {"name":"betterui-neoforge-1.21.1-%1$s.jar","digest":"sha256:%3$s","size":%2$d,
                  "browser_download_url":"https://evil.example.org/other.jar"}]}""".formatted(version, size, sha256);
    }

    @Test
    void readsTheVersionSizeAndChecksum() {
        Release release = Release.parse(json("3.3.1", 1_614_186, SHA));
        assertEquals(new Release(new ModVersion(3, 3, 1), 1_614_186, SHA), release);
        assertEquals(NAME, release.fileName());
    }

    @ParameterizedTest
    @CsvSource({"draft, true", "prerelease, true", "draft, null", "tag_name, '\"3.3.1\"'", "tag_name, '\"v3.3.1-beta\"'",
            "tag_name, '\"v../../3.3.1\"'", "tag_name, null", "assets, []", "assets, null", "assets, '[5]'"})
    void refusesAReleaseThatIsNotFinishedOrNotOurs(String key, String value) {
        JsonObject root = root();
        root.add(key, JsonParser.parseString(value));
        assertRefused(root);
    }

    @ParameterizedTest
    @CsvSource({"digest, null", "digest, '\"\"'", "digest, '\"sha256:1234\"'", "digest, '\"md5:" + SHA + "\"'",
            "name, '\"betterui-neoforge-1.21.1-3.3.2.jar\"'", "name, '\"betterui-neoforge-1.21.2-3.3.1.jar\"'",
            "name, '\"other-3.3.1.jar\"'", "size, 0", "size, -1", "size, 20971521", "size, '\"big\"'", "size, null"})
    void refusesAJarWithoutChecksumOrWithAnotherNameOrSize(String key, String value) {
        JsonObject root = root();
        root.getAsJsonArray("assets").get(1).getAsJsonObject().add(key, JsonParser.parseString(value));
        assertRefused(root);
    }

    @Test
    void refusesAMissingChecksum() {
        JsonObject root = root();
        root.getAsJsonArray("assets").get(1).getAsJsonObject().remove("digest");
        assertRefused(root);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{", "[]", "null", "5", "{}", "<html></html>", "{\"message\":\"API rate limit exceeded\"}"})
    void refusesBrokenAnswers(String json) {
        assertThrows(JsonParseException.class, () -> Release.parse(json));
    }

    private static JsonObject root() {
        return JsonParser.parseString(json("3.3.1", 1_614_186, SHA)).getAsJsonObject();
    }

    private static void assertRefused(JsonObject root) {
        assertThrows(JsonParseException.class, () -> Release.parse(root.toString()));
    }
}
