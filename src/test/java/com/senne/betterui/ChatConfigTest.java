package com.senne.betterui;

import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatConfigTest {
    private static final String DEFAULT_URL = "";
    private static final String LEGACY_URL = "https://example.com/emotes";

    @TempDir
    Path directory;
    private ChatConfig.Values original;

    @BeforeEach
    void rememberConfig() {
        original = ChatConfig.current();
    }

    @AfterEach
    void restoreConfig() {
        ChatConfig.set(directory.resolve("restore.json"), original);
    }

    @Test
    void chatHeadsAndRankBadgesAreOnByDefault() {
        ChatConfig.set(directory.resolve("betterui-client.json"), ChatConfig.DEFAULTS);
        assertTrue(ChatConfig.chatHeads());
        assertTrue(ChatConfig.rankBadges());
    }

    @Test
    void noServerIsConfiguredByDefault() throws IOException {
        Path file = directory.resolve("betterui-client.json");
        ChatConfig.set(file, ChatConfig.DEFAULTS);
        assertEquals("", ChatConfig.apiBaseUrl());
        assertEquals("", ChatConfig.emotesUrl());
        assertEquals("", savedText(file, "apiBaseUrl"));
        assertEquals("", savedText(file, "emotesUrl"));
    }

    @ParameterizedTest
    @CsvSource({
            "https://bot.example.org, https://bot.example.org",
            "https://bot.example.org/, https://bot.example.org",
            "https://bot.example.org/prefix, https://bot.example.org/prefix",
            "https://bot.example.org/prefix/, https://bot.example.org/prefix"
    })
    void theEmotesAreResolvedFromTheApiBase(String configured, String base) {
        use("{\"apiBaseUrl\":\"" + configured + "\"}");
        assertEquals(base, ChatConfig.apiBaseUrl());
        assertEquals(base + "/clanker/api/v1/emotes", ChatConfig.emotesUrl());
    }

    @Test
    void aLegacyEmotesUrlIsUsedUnchangedWithoutAnApiBase() {
        for (String json : new String[] {
                "{\"emotesUrl\":\"" + LEGACY_URL + "\"}",
                "{\"apiBaseUrl\":\"\",\"emotesUrl\":\"" + LEGACY_URL + "\"}"}) {
            use(json);
            assertEquals("", ChatConfig.apiBaseUrl());
            assertEquals(LEGACY_URL, ChatConfig.emotesUrl());
        }
    }

    @Test
    void theApiBaseWinsOverALegacyEmotesUrl() {
        use("{\"apiBaseUrl\":\"https://bot.example.org\",\"emotesUrl\":\"" + LEGACY_URL + "\"}");
        assertEquals("https://bot.example.org/clanker/api/v1/emotes", ChatConfig.emotesUrl());
    }

    @Test
    void changingOtherSettingsKeepsBothUrls() throws IOException {
        Path file = directory.resolve("betterui-client.json");
        ChatConfig.Values changed = ChatConfig.parse(
                "{\"apiBaseUrl\":\"https://bot.example.org\",\"emotesUrl\":\"" + LEGACY_URL + "\"}")
                .toggled(ChatConfig.Feature.CHAT_HEADS)
                .withStyle(UiStyle.MODERN);
        ChatConfig.set(file, changed);
        assertEquals("https://bot.example.org", savedText(file, "apiBaseUrl"));
        assertEquals(LEGACY_URL, savedText(file, "emotesUrl"));
        assertEquals(changed, ChatConfig.load(file));
        assertEquals("https://bot.example.org", ChatConfig.apiBaseUrl());
    }

    @Test
    void missingFileIsCreatedWithTheDefaults() throws IOException {
        Path file = directory.resolve("betterui-client.json");
        assertEquals(ChatConfig.DEFAULTS, ChatConfig.load(file));
        assertEquals(ChatConfig.DEFAULTS, ChatConfig.parse(Files.readString(file)));
        assertTrue(JsonParser.parseString(Files.readString(file)).getAsJsonObject().get("rankBadges").getAsBoolean());
    }

    @Test
    void configuredValuesReplaceTheDefaults() {
        assertEquals(values(false, false, "https://example.com/emotes"), ChatConfig.parse(
                "{\"chatHeads\":false,\"rankBadges\":false,\"emotesUrl\":\"https://example.com/emotes\"}"));
        assertEquals(values(false, true, DEFAULT_URL), ChatConfig.parse("{\"chatHeads\":false}"));
        assertEquals(values(true, false, DEFAULT_URL), ChatConfig.parse("{\"rankBadges\":false}"));
    }

    @Test
    void disabledRankBadgesAreLoadedFromTheFile() throws IOException {
        Path file = Files.writeString(directory.resolve("betterui-client.json"), "{\"rankBadges\":false}");
        assertEquals(values(true, false, DEFAULT_URL), ChatConfig.load(file));
        assertEquals("{\"rankBadges\":false}", Files.readString(file));
    }

    @Test
    void invalidFileKeepsTheDefaultsAndIsNotOverwritten() throws IOException {
        Path file = Files.writeString(directory.resolve("betterui-client.json"), "{\"chatHeads\":\"yes\"}");
        assertEquals(ChatConfig.DEFAULTS, ChatConfig.load(file));
        assertEquals("{\"chatHeads\":\"yes\"}", Files.readString(file));
        assertThrows(JsonParseException.class, () -> ChatConfig.parse("[]"));
        assertThrows(JsonParseException.class, () -> ChatConfig.parse("{\"emotesUrl\":5}"));
        assertThrows(JsonParseException.class, () -> ChatConfig.parse("{\"apiBaseUrl\":5}"));
        assertThrows(JsonParseException.class, () -> ChatConfig.parse("{\"rankBadges\":\"off\"}"));
    }

    private void use(String json) {
        ChatConfig.set(directory.resolve("betterui-client.json"), ChatConfig.parse(json));
    }

    private static String savedText(Path file, String key) throws IOException {
        return JsonParser.parseString(Files.readString(file)).getAsJsonObject().get(key).getAsString();
    }

    private static ChatConfig.Values values(boolean chatHeads, boolean rankBadges, String emotesUrl) {
        return new ChatConfig.Values(chatHeads, rankBadges, emotesUrl, UiStyle.MINECRAFT_PLUS, true, true, true, true);
    }
}
