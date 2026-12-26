package com.senne.betterui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.Nullable;

/** A published version of this mod with the size and checksum that GitHub gives for its jar. */
record Release(ModVersion version, int size, String sha256) {
    static final int MAX_BYTES = 20 * 1024 * 1024;
    private static final Pattern DIGEST = Pattern.compile("sha256:([0-9a-f]{64})");

    String fileName() {
        return "betterui-neoforge-1.21.1-" + version + ".jar";
    }

    /** Reads the answer of GitHub, and throws when it is not a finished release with exactly our jar. */
    static Release parse(String json) {
        if (!(JsonParser.parseString(json) instanceof JsonObject root) || !(root.get("assets") instanceof JsonArray assets)) {
            throw new JsonParseException("Expected a release");
        }
        if (value(root, "draft").getAsBoolean() || value(root, "prerelease").getAsBoolean()) {
            throw new JsonParseException("Not a finished release");
        }
        String tag = value(root, "tag_name").getAsString();
        ModVersion version = tag.startsWith("v") ? ModVersion.parse(tag.substring(1)) : null;
        if (version == null) {
            throw new JsonParseException("Unknown version " + tag);
        }
        for (JsonElement asset : assets) {
            Release release = asset instanceof JsonObject file ? parse(version, file) : null;
            if (release != null) {
                return release;
            }
        }
        throw new JsonParseException("Release " + version + " has no usable jar");
    }

    @Nullable
    private static Release parse(ModVersion version, JsonObject asset) {
        Release release = new Release(version, 0, "");
        if (!value(asset, "name").getAsString().equals(release.fileName())) {
            return null;
        }
        Matcher digest = DIGEST.matcher(value(asset, "digest").getAsString());
        JsonPrimitive size = value(asset, "size");
        boolean fits = size.isNumber() && size.getAsLong() > 0 && size.getAsLong() <= MAX_BYTES;
        return fits && digest.matches() ? new Release(version, size.getAsInt(), digest.group(1)) : null;
    }

    private static JsonPrimitive value(JsonObject json, String key) {
        if (json.get(key) instanceof JsonPrimitive value) {
            return value;
        }
        throw new JsonParseException("The release has no " + key);
    }
}
