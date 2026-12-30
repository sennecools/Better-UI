package com.senne.betterui;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ServerSettingsTest {
    @TempDir
    Path directory;

    @ParameterizedTest
    @CsvSource({
            "https://bot.example.org, https://bot.example.org",
            "https://bot.example.org/, https://bot.example.org",
            "https://example.org:8443/mybot//, https://example.org:8443/mybot"
    })
    void acceptsAPublicHttpsAddress(String url, String expected) {
        assertEquals(expected, ServerSettings.normalize(url));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "", "  ", "bot.example.org", "http://bot.example.org", "file:///etc/passwd", "https://localhost", "https://localhost:8080",
            "https://127.0.0.1", "https://192.168.1.1/admin", "https://2130706433", "https://0x7f.1", "https://[::1]", "https://router.local",
            "https://nas.home.arpa", "https://metadata.google.internal", "https://user@bot.example.org", "https://bot.example.org?x=1",
            "https://bot.example.org#x", "https://bot example.org"
    })
    void ignoresEverythingElse(String url) {
        assertEquals("", ServerSettings.normalize(url));
    }

    @Test
    void ignoresAnAddressOverTheLimit() {
        assertEquals("", ServerSettings.normalize("https://example.org/" + "x".repeat(ServerSettings.MAX_LENGTH)));
    }

    @Test
    void createsADefaultFileThatLoadsAgain() throws IOException {
        Path file = directory.resolve("config").resolve("betterui-server.json");
        assertEquals(ServerSettings.DEFAULTS, ServerSettings.load(file));
        String created = Files.readString(file);
        assertEquals(ServerSettings.DEFAULTS, ServerSettings.load(file));
        assertEquals(created, Files.readString(file));
        Files.writeString(file, created.replace("\"apiBaseUrl\": \"\"", "\"apiBaseUrl\": \"https://bot.example.org/\"").replace("false", "true"));
        assertEquals(new ServerSettings.Values("https://bot.example.org", true, Welcome.NONE), ServerSettings.load(file));
    }

    @Test
    void aFileFromAnOlderVersionKeepsTheReminderOff() throws IOException {
        Path file = directory.resolve("betterui-server.json");
        Files.writeString(file, "{\"apiBaseUrl\":\"https://bot.example.org\"}");
        assertEquals(new ServerSettings.Values("https://bot.example.org", false, Welcome.NONE), ServerSettings.load(file));
        Files.writeString(file, "{\"apiBaseUrl\":\"http://10.0.0.1\",\"downloadReminder\":true}");
        assertEquals(new ServerSettings.Values("", true, Welcome.NONE), ServerSettings.load(file));
    }

    @Test
    void readsTheWelcomeAndLeavesOutWhatItCannotUse() throws IOException {
        Path file = directory.resolve("betterui-server.json");
        Files.writeString(file,
                "{\"networkName\":\" Sen's Network \",\"discordUrl\":\"http://discord.gg/example\","
                        + "\"websiteUrl\":\"https://example.org/\",\"patreonUrl\":\"https://patreon.com/example\"}");
        assertEquals(new Welcome("Sen's Network", "https://example.org", "https://patreon.com/example", ""), ServerSettings.load(file).welcome());
        Files.writeString(file, "{\"networkName\":\"" + "x".repeat(Welcome.MAX_NAME_LENGTH + 1) + "\"}");
        assertEquals(Welcome.NONE, ServerSettings.load(file).welcome());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "[]", "{}", "{\"apiBaseUrl\":5}", "{\"apiBaseUrl\":[]}", "{\"downloadReminder\":\"yes\"}", "{"})
    void anUnusableFileIsKeptAndGivesTheDefaults(String json) throws IOException {
        Path file = directory.resolve("betterui-server.json");
        Files.writeString(file, json);
        assertEquals(ServerSettings.DEFAULTS, ServerSettings.load(file));
        assertEquals(json, Files.readString(file));
    }
}
