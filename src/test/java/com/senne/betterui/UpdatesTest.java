package com.senne.betterui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.util.List;
import java.util.Objects;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UpdatesTest {
    private static final ModVersion NEW = new ModVersion(3, 3, 1);

    // Any server can send the same click, so it must not lead further than our own question.
    @Test
    void theChatButtonOnlyOpensOurScreenOrTheFixedPage() {
        assertEquals(List.of(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/ui update")), clicks(Updates.chatMessage(NEW, true)));
        assertEquals(List.of(new ClickEvent(ClickEvent.Action.OPEN_URL, "https://github.com/sennecools/Better-UI/releases/latest")),
                clicks(Updates.chatMessage(NEW, false)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"title", "join.title", "available", "confirm", "manual", "none", "downloading", "downloading_version", "ready",
            "up_to_date", "unsupported", "failed", "update", "later", "download", "quit", "close", "hide", "update.description"})
    void everyTextIsInTheLanguageFile(String key) throws IOException {
        try (Reader reader = new InputStreamReader(UpdatesTest.class.getResourceAsStream("/assets/betterui/lang/en_us.json"))) {
            JsonObject texts = JsonParser.parseReader(reader).getAsJsonObject();
            assertTrue(texts.has("update.betterui." + key));
        }
    }

    private static List<ClickEvent> clicks(Component message) {
        return message.toFlatList().stream().map(part -> part.getStyle().getClickEvent()).filter(Objects::nonNull).toList();
    }
}
