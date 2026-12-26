package com.senne.betterui;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import org.slf4j.Logger;

/** What a dedicated server offers its players: the address of its bot, and a reminder for those without the current mod. */
final class ServerSettings {
    static final int MAX_LENGTH = 256;
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String FILE_NAME = "betterui-server.json";
    private static final String API_BASE = "apiBaseUrl";
    private static final String REMINDER = "downloadReminder";
    static final Values DEFAULTS = new Values("", false);
    // Clients open this address, so it has to be a public name and never an address in their own network.
    private static final Pattern PUBLIC_HOST = Pattern.compile("(?i)([a-z0-9]([a-z0-9-]*[a-z0-9])?\\.)+[a-z][a-z0-9-]*[a-z0-9]");
    private static final Pattern LOCAL_HOST = Pattern.compile("(?i).*\\.(local|localhost|internal|lan|home|arpa)");
    private static volatile Values values = DEFAULTS;

    record Values(String apiBaseUrl, boolean downloadReminder) {
    }

    private ServerSettings() {
    }

    static Values current() {
        return values;
    }

    static void onServerStarting(ServerStartingEvent event) {
        if (event.getServer().isDedicatedServer()) {
            values = load(FMLPaths.CONFIGDIR.get().resolve(FILE_NAME));
        }
    }

    static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Network.sendVersion(player, BetterUi.version());
        String address = values.apiBaseUrl();
        if (!address.isEmpty()) {
            Network.sendApiBase(player, address);
        }
    }

    static Values load(Path file) {
        try {
            if (Files.notExists(file)) {
                Files.createDirectories(file.getParent());
                Files.writeString(file, "{\n  \"" + API_BASE + "\": \"\",\n  \"" + REMINDER + "\": false\n}\n");
                return DEFAULTS;
            }
            return parse(Files.readString(file));
        } catch (IOException | JsonParseException invalid) {
            LOGGER.warn("Could not load {}, using the default server settings", file, invalid);
            return DEFAULTS;
        }
    }

    private static Values parse(String json) {
        if (!(JsonParser.parseString(json) instanceof JsonObject root)) {
            throw new JsonParseException("Expected a JSON object");
        }
        JsonPrimitive address = primitive(root, API_BASE, new JsonPrimitive(DEFAULTS.apiBaseUrl()));
        JsonPrimitive reminder = primitive(root, REMINDER, new JsonPrimitive(DEFAULTS.downloadReminder()));
        if (!address.isString() || !reminder.isBoolean()) {
            throw new JsonParseException(API_BASE + " must be a text, and " + REMINDER + " must be true or false");
        }
        String valid = normalize(address.getAsString());
        if (valid.isEmpty() && !address.getAsString().isBlank()) {
            LOGGER.warn("Ignoring {}, it needs a public https address such as https://bot.example.org", API_BASE);
        }
        return new Values(valid, reminder.getAsBoolean());
    }

    private static JsonPrimitive primitive(JsonObject root, String key, JsonPrimitive fallback) {
        JsonElement value = root.has(key) ? root.get(key) : fallback;
        if (value instanceof JsonPrimitive primitive) {
            return primitive;
        }
        throw new JsonParseException(key + " must be a single value");
    }

    /** The address without a slash at the end, or empty when it is not a public https address. */
    static String normalize(String url) {
        String text = url.strip().replaceFirst("/+$", "");
        if (text.isEmpty() || text.length() > MAX_LENGTH) {
            return "";
        }
        try {
            URI uri = new URI(text);
            String host = uri.getHost();
            boolean valid = "https".equalsIgnoreCase(uri.getScheme())
                    && host != null && PUBLIC_HOST.matcher(host).matches() && !LOCAL_HOST.matcher(host).matches()
                    && uri.getRawUserInfo() == null && uri.getRawQuery() == null && uri.getRawFragment() == null;
            return valid ? text : "";
        } catch (URISyntaxException malformed) {
            return "";
        }
    }
}
