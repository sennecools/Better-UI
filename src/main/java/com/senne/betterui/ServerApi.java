package com.senne.betterui;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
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

/** The bot address that a dedicated server gives to its players, so that they do not have to configure it themselves. */
final class ServerApi {
    static final int MAX_LENGTH = 256;
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String FILE_NAME = "betterui-server.json";
    private static final String KEY = "apiBaseUrl";
    // Clients open this address, so it has to be a public name and never an address in their own network.
    private static final Pattern PUBLIC_HOST = Pattern.compile("(?i)([a-z0-9]([a-z0-9-]*[a-z0-9])?\\.)+[a-z][a-z0-9-]*[a-z0-9]");
    private static final Pattern LOCAL_HOST = Pattern.compile("(?i).*\\.(local|localhost|internal|lan|home|arpa)");
    private static volatile String address = "";

    private ServerApi() {
    }

    static void onServerStarting(ServerStartingEvent event) {
        if (event.getServer().isDedicatedServer()) {
            address = load(FMLPaths.CONFIGDIR.get().resolve(FILE_NAME));
        }
    }

    static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!address.isEmpty() && event.getEntity() instanceof ServerPlayer player) {
            Network.sendApiBase(player, address);
        }
    }

    static String load(Path file) {
        try {
            if (Files.notExists(file)) {
                Files.createDirectories(file.getParent());
                Files.writeString(file, "{\n  \"" + KEY + "\": \"\"\n}\n");
                return "";
            }
            String configured = parse(Files.readString(file));
            String valid = normalize(configured);
            if (valid.isEmpty() && !configured.isBlank()) {
                LOGGER.warn("Ignoring {} in {}, it needs a public https address such as https://bot.example.org", KEY, file);
            }
            return valid;
        } catch (IOException | JsonParseException invalid) {
            LOGGER.warn("Could not load {}, players get no bot address from this server", file, invalid);
            return "";
        }
    }

    private static String parse(String json) {
        JsonElement value = JsonParser.parseString(json) instanceof JsonObject root ? root.get(KEY) : null;
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
            throw new JsonParseException("Expected a JSON object with the text \"" + KEY + "\"");
        }
        return value.getAsString();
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
