package com.senne.betterui;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

/** What the client does with the notices of our mods; each handler is set once while the client starts and runs on the client thread. */
final class NoticeHandlers {
    private static final Logger LOGGER = LogUtils.getLogger();

    @Nullable
    private static Consumer<JsonObject> level;
    @Nullable
    private static BiConsumer<NoticeKind, JsonObject> notices;

    private NoticeHandlers() {
    }

    /** Takes the notices of {@link NoticeKind#LEVEL_POPUP}. */
    static void level(Consumer<JsonObject> handler) {
        level = handler;
    }

    /** Takes the notices of every other kind. */
    static void notices(BiConsumer<NoticeKind, JsonObject> handler) {
        notices = handler;
    }

    /** Ignores a kind that this version does not know and text that is not a JSON object. */
    static void receive(String kind, String json) {
        NoticeKind known = NoticeKind.find(kind);
        JsonObject data = parse(json);
        if (known == null || data == null) {
            return;
        }
        try {
            if (known != NoticeKind.LEVEL_POPUP) {
                if (notices != null) {
                    notices.accept(known, data);
                }
            } else if (level != null) {
                level.accept(data);
            }
        } catch (RuntimeException broken) {
            LOGGER.warn("Could not show a {} notice", kind, broken);
        }
    }

    @Nullable
    static JsonObject parse(String json) {
        try {
            JsonElement element = JsonParser.parseString(json);
            return element.isJsonObject() ? element.getAsJsonObject() : null;
        } catch (JsonParseException broken) {
            return null;
        }
    }
}
