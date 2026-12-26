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

class ServerApiTest {
    @TempDir
    Path directory;

    @ParameterizedTest
    @CsvSource({
            "https://bot.example.org, https://bot.example.org",
            "https://bot.example.org/, https://bot.example.org",
            "https://example.org:8443/mybot//, https://example.org:8443/mybot"
    })
    void acceptsAPublicHttpsAddress(String url, String expected) {
        assertEquals(expected, ServerApi.normalize(url));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "", "  ", "bot.example.org", "http://bot.example.org", "file:///etc/passwd", "https://localhost", "https://localhost:8080",
            "https://127.0.0.1", "https://192.168.1.1/admin", "https://2130706433", "https://0x7f.1", "https://[::1]", "https://router.local",
            "https://nas.home.arpa", "https://metadata.google.internal", "https://user@bot.example.org", "https://bot.example.org?x=1",
            "https://bot.example.org#x", "https://bot example.org"
    })
    void ignoresEverythingElse(String url) {
        assertEquals("", ServerApi.normalize(url));
    }

    @Test
    void ignoresAnAddressOverTheLimit() {
        assertEquals("", ServerApi.normalize("https://example.org/" + "x".repeat(ServerApi.MAX_LENGTH)));
    }

    @Test
    void createsAnEmptyFileThatLoadsAgain() throws IOException {
        Path file = directory.resolve("config").resolve("betterui-server.json");
        assertEquals("", ServerApi.load(file));
        String created = Files.readString(file);
        assertEquals("", ServerApi.load(file));
        assertEquals(created, Files.readString(file));
        Files.writeString(file, created.replace("\"\"", "\"https://bot.example.org/\""));
        assertEquals("https://bot.example.org", ServerApi.load(file));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "[]", "{}", "{\"apiBaseUrl\":5}", "{\"apiBaseUrl\":\"http://10.0.0.1\"}", "{"})
    void keepsAnUnusableFileAndGivesNoAddress(String json) throws IOException {
        Path file = directory.resolve("betterui-server.json");
        Files.writeString(file, json);
        assertEquals("", ServerApi.load(file));
        assertEquals(json, Files.readString(file));
    }
}
