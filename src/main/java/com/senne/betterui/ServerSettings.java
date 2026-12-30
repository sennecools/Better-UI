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

/** What a dedicated server offers its players: the address of its bot, a reminder for those without the current mod, and a welcome. */
final class ServerSettings {
    static final int MAX_LENGTH = 256;
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String FILE_NAME = "betterui-server.json";
    private static final String API_BASE = "apiBaseUrl";
    private static final String REMINDER = "downloadReminder";
    private static final String NETWORK_NAME = "networkName";
    private static final String DISCORD_URL = "discordUrl";
    private static final String WEBSITE_URL = "websiteUrl";
    private static final String PATREON_URL = "patreonUrl";
    static final Values DEFAULTS = new Values("", false, Welcome.NONE);
    // Clients open this address, so it has to be a public name and never an address in their own network.
    private static final Pattern PUBLIC_HOST = Pattern.compile("(?i)([a-z0-9]([a-z0-9-]*[a-z0-9])?\\.)+[a-z][a-z0-9-]*[a-z0-9]");
    private static final Pattern LOCAL_HOST = Pattern.compile("(?i).*\\.(local|localhost|internal|lan|home|arpa)");
    private static volatile Values values = DEFAULTS;

    record Values(String apiBaseUrl, boolean downloadReminder, Welcome welcome) {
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
        Welcome welcome = values.welcome();
        if (!welcome.name().isEmpty() && !Network.sendWelcome(player, welcome)) {
            player.sendSystemMessage(welcome.message());
        }
    }

    static Values load(Path file) {
        try {
            if (Files.notExists(file)) {
                Files.createDirectories(file.getParent());
                Files.writeString(file, """
                        {
                          "apiBaseUrl": "",
                          "downloadReminder": false,
                          "networkName": "",
                          "websiteUrl": "",
                          "patreonUrl": "",
                          "discordUrl": ""
                        }
                        """);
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
        JsonPrimitive reminder = primitive(root, REMINDER, new JsonPrimitive(DEFAULTS.downloadReminder()));
        if (!reminder.isBoolean()) {
            throw new JsonParseException(REMINDER + " must be true or false");
        }
        String name = text(root, NETWORK_NAME).strip();
        if (name.length() > Welcome.MAX_NAME_LENGTH) {
            LOGGER.warn("Ignoring {}, it can have at most {} characters", NETWORK_NAME, Welcome.MAX_NAME_LENGTH);
            name = "";
        }
        Welcome welcome = new Welcome(name,
                address(root, WEBSITE_URL), address(root, PATREON_URL), address(root, DISCORD_URL));
        return new Values(address(root, API_BASE), reminder.getAsBoolean(), welcome);
    }

    private static String address(JsonObject root, String key) {
        String address = text(root, key);
        String valid = normalize(address);
        if (valid.isEmpty() && !address.isBlank()) {
            LOGGER.warn("Ignoring {}, it needs a public https address such as https://example.org", key);
        }
        return valid;
    }

    private static String text(JsonObject root, String key) {
        JsonPrimitive value = primitive(root, key, new JsonPrimitive(""));
        if (!value.isString()) {
            throw new JsonParseException(key + " must be a text");
        }
        return value.getAsString();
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
