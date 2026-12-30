package com.senne.betterui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Objects;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.gui.LoadingErrorScreen;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import sun.misc.Unsafe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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

    // Loading errors have a screen of their own, and a version that ends there has to go back.
    @Test
    void onlyAScreenOfAWorkingGameEndsTheTrial() throws Exception {
        for (Class<? extends Screen> works : List.of(TitleScreen.class, JoinMultiplayerScreen.class, ConnectScreen.class, DisconnectedScreen.class)) {
            assertTrue(Updates.provesStart(allocate(works)), works.getName());
        }
        assertFalse(Updates.provesStart(allocate(LoadingErrorScreen.class)));
        assertFalse(Updates.provesStart(null));
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        Field unsafe = Unsafe.class.getDeclaredField("theUnsafe");
        unsafe.setAccessible(true);
        return type.cast(((Unsafe) unsafe.get(null)).allocateInstance(type));
    }

    private static List<ClickEvent> clicks(Component message) {
        return message.toFlatList().stream().map(part -> part.getStyle().getClickEvent()).filter(Objects::nonNull).toList();
    }
}
