package com.senne.betterui;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import org.jetbrains.annotations.Nullable;

/** A small JSON file that another game can read at any moment, so it is always replaced as a whole. */
final class UpdateFile {
    private UpdateFile() {
    }

    /** Empty when there is no file yet. Throws a JsonParseException when the file holds something else than an object. */
    static JsonObject read(Path file) throws IOException {
        if (Files.notExists(file)) {
            return new JsonObject();
        }
        if (JsonParser.parseString(Files.readString(file)) instanceof JsonObject root) {
            return root;
        }
        throw new JsonParseException("Expected an object in " + file);
    }

    static void write(Path file, JsonObject root) throws IOException {
        Files.createDirectories(file.getParent());
        Path partial = Files.createTempFile(file.getParent(), "state", ".tmp");
        try {
            Files.writeString(partial, new Gson().toJson(root));
            Files.move(partial, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(partial);
        }
    }

    static long number(JsonObject root, String key) {
        try {
            return root.get(key) instanceof JsonPrimitive value && value.isNumber() ? value.getAsLong() : 0;
        } catch (NumberFormatException invalid) {
            return 0;
        }
    }

    static String text(JsonObject root, String key) {
        return root.get(key) instanceof JsonPrimitive value && value.isString() ? value.getAsString() : "";
    }

    @Nullable
    static ModVersion version(JsonObject root, String key) {
        return ModVersion.parse(text(root, key));
    }

    static String text(@Nullable ModVersion version) {
        return version == null ? "" : version.toString();
    }
}
