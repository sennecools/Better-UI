package com.senne.betterui;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import org.slf4j.Logger;

@EventBusSubscriber(modid = "betterui", value = Dist.CLIENT)
public final class ChatConfig {
    static final Values DEFAULTS = new Values(true, true, "");
    static final String API_PATH = "/clanker/api/v1/";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String FILE_NAME = "betterui-client.json";
    private static volatile Values values = DEFAULTS;
    private static volatile String serverApiBaseUrl = "";

    /** The parts of the mod that can be switched off one by one. */
    public enum Feature {
        CHAT_HEADS("chatHeads"),
        RANK_BADGES("rankBadges"),
        DISCORD_EMOTES("discordEmotes"),
        INLINE_IMAGES("inlineImages"),
        CHAT_ANIMATIONS("chatAnimations"),
        REPLY_BANNERS("replyBanners"),
        UPDATE_CHECK("updateCheck"),
        AUTO_UPDATE("autoUpdate"),
        MENU_ANIMATIONS("menuAnimations");

        private final String key;

        Feature(String key) {
            this.key = key;
        }

        /** The vanilla style turns off everything that changes the look of the game. */
        boolean worksIn(UiStyle style) {
            return this == UPDATE_CHECK || this == AUTO_UPDATE || style != UiStyle.VANILLA;
        }
    }

    /** The settings as saved, so the toggles keep their value while the vanilla style ignores them. */
    public record Values(boolean chatHeads, boolean rankBadges, String emotesUrl, UiStyle uiStyle, boolean discordEmotes,
            boolean inlineImages, boolean chatAnimations, boolean replyBanners, String apiBaseUrl, boolean updateCheck,
            boolean autoUpdate, boolean menuAnimations) {
        public Values {
            apiBaseUrl = apiBaseUrl.strip().replaceFirst("/+$", "");
        }

        public Values(boolean chatHeads, boolean rankBadges, String emotesUrl, UiStyle uiStyle, boolean discordEmotes,
                boolean inlineImages, boolean chatAnimations, boolean replyBanners) {
            this(chatHeads, rankBadges, emotesUrl, uiStyle, discordEmotes, inlineImages, chatAnimations, replyBanners, "",
                    true, true, true);
        }

        Values(boolean chatHeads, boolean rankBadges, String emotesUrl) {
            this(chatHeads, rankBadges, emotesUrl, UiStyle.MINECRAFT_PLUS, true, true, true, true);
        }

        public boolean enabled(Feature feature) {
            return switch (feature) {
                case CHAT_HEADS -> chatHeads;
                case RANK_BADGES -> rankBadges;
                case DISCORD_EMOTES -> discordEmotes;
                case INLINE_IMAGES -> inlineImages;
                case CHAT_ANIMATIONS -> chatAnimations;
                case REPLY_BANNERS -> replyBanners;
                case UPDATE_CHECK -> updateCheck;
                case AUTO_UPDATE -> autoUpdate;
                case MENU_ANIMATIONS -> menuAnimations;
            };
        }

        public Values toggled(Feature feature) {
            return new Values(chatHeads ^ (feature == Feature.CHAT_HEADS),
                    rankBadges ^ (feature == Feature.RANK_BADGES),
                    emotesUrl,
                    uiStyle,
                    discordEmotes ^ (feature == Feature.DISCORD_EMOTES),
                    inlineImages ^ (feature == Feature.INLINE_IMAGES),
                    chatAnimations ^ (feature == Feature.CHAT_ANIMATIONS),
                    replyBanners ^ (feature == Feature.REPLY_BANNERS),
                    apiBaseUrl,
                    updateCheck ^ (feature == Feature.UPDATE_CHECK),
                    autoUpdate ^ (feature == Feature.AUTO_UPDATE),
                    menuAnimations ^ (feature == Feature.MENU_ANIMATIONS));
        }

        public Values withStyle(UiStyle style) {
            return new Values(chatHeads, rankBadges, emotesUrl, style, discordEmotes, inlineImages, chatAnimations, replyBanners,
                    apiBaseUrl, updateCheck, autoUpdate, menuAnimations);
        }
    }

    private ChatConfig() {
    }

    public static Values current() {
        return values;
    }

    public static UiStyle uiStyle() {
        return values.uiStyle();
    }

    public static boolean modern() {
        return uiStyle() == UiStyle.MODERN;
    }

    public static boolean overridesEnabled() {
        return uiStyle() != UiStyle.VANILLA;
    }

    public static boolean chatHeads() {
        return active(Feature.CHAT_HEADS);
    }

    public static boolean rankBadges() {
        return active(Feature.RANK_BADGES);
    }

    public static boolean discordEmotes() {
        return active(Feature.DISCORD_EMOTES);
    }

    public static boolean inlineImages() {
        return active(Feature.INLINE_IMAGES);
    }

    public static boolean chatAnimations() {
        return active(Feature.CHAT_ANIMATIONS);
    }

    public static boolean replyBanners() {
        return active(Feature.REPLY_BANNERS);
    }

    static boolean menuAnimations() {
        return active(Feature.MENU_ANIMATIONS);
    }

    static boolean updateCheck() {
        return active(Feature.UPDATE_CHECK);
    }

    /** Without the check there are no updates at all. */
    static boolean autoUpdate() {
        return updateCheck() && active(Feature.AUTO_UPDATE);
    }

    /**
     * The public origin of the bot, with an optional path but no trailing slash, or empty when there is none. The player's
     * own setting goes before the address that the current server sent.
     */
    public static String apiBaseUrl() {
        String own = values.apiBaseUrl();
        return own.isEmpty() ? serverApiBaseUrl : own;
    }

    /** Where the emote list is: the player's own API base, then the older emotesUrl setting, then the server's API base. */
    public static String emotesUrl() {
        Values current = values;
        if (current.apiBaseUrl().isEmpty() && !current.emotesUrl().isBlank()) {
            return current.emotesUrl();
        }
        String base = apiBaseUrl();
        return base.isEmpty() ? "" : base + API_PATH + "emotes";
    }

    /** Uses the bot of the current server until the player leaves it; an address that is not public is ignored. */
    static void setServerApiBaseUrl(String url) {
        serverApiBaseUrl = ServerSettings.normalize(url);
    }

    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        serverApiBaseUrl = "";
    }

    private static boolean active(Feature feature) {
        Values current = values;
        return feature.worksIn(current.uiStyle()) && current.enabled(feature);
    }

    // Runs before EmoteCatalog, which needs the configured URL during the same event.
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void onClientSetup(FMLClientSetupEvent event) {
        values = load(configFile());
    }

    /** Applies the settings right away and saves them; a failed save only loses them after a restart. */
    public static void set(Values next) {
        set(configFile(), next);
    }

    static synchronized void set(Path file, Values next) {
        values = next;
        try {
            setInvalidAside(file);
            write(file, next);
        } catch (IOException failed) {
            LOGGER.warn("Could not save the chat settings in {}", file, failed);
        }
    }

    static Values load(Path file) {
        try {
            if (Files.notExists(file)) {
                write(file, DEFAULTS);
                return DEFAULTS;
            }
            return parse(Files.readString(file));
        } catch (IOException | JsonParseException invalid) {
            LOGGER.warn("Could not load {}, using the default chat settings", file, invalid);
            return DEFAULTS;
        }
    }

    static Values parse(String json) {
        JsonElement element = JsonParser.parseString(json);
        if (!element.isJsonObject()) {
            throw new JsonParseException("Expected a JSON object");
        }
        JsonObject root = element.getAsJsonObject();
        return new Values(toggle(root, Feature.CHAT_HEADS),
                toggle(root, Feature.RANK_BADGES),
                text(root, "emotesUrl", DEFAULTS.emotesUrl()),
                style(root),
                toggle(root, Feature.DISCORD_EMOTES),
                toggle(root, Feature.INLINE_IMAGES),
                toggle(root, Feature.CHAT_ANIMATIONS),
                toggle(root, Feature.REPLY_BANNERS),
                text(root, "apiBaseUrl", DEFAULTS.apiBaseUrl()),
                toggle(root, Feature.UPDATE_CHECK),
                toggle(root, Feature.AUTO_UPDATE),
                toggle(root, Feature.MENU_ANIMATIONS));
    }

    private static Path configFile() {
        return FMLPaths.CONFIGDIR.get().resolve(FILE_NAME);
    }

    // A file that failed to load may still hold custom URLs, so it is kept next to the new one.
    private static void setInvalidAside(Path file) throws IOException {
        if (Files.notExists(file)) {
            return;
        }
        try {
            parse(Files.readString(file));
        } catch (IOException | JsonParseException invalid) {
            Path backup = file.resolveSibling(file.getFileName() + ".invalid");
            Files.move(file, backup, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            LOGGER.warn("Replacing the invalid {}, the old file was moved to {}", file, backup, invalid);
        }
    }

    private static void write(Path file, Values values) throws IOException {
        Path partial = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(partial, toJson(values));
        Files.move(partial, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
    }

    private static boolean toggle(JsonObject root, Feature feature) {
        JsonElement value = root.get(feature.key);
        if (value == null) {
            return DEFAULTS.enabled(feature);
        }
        if (!(value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean())) {
            throw new JsonParseException(feature.key + " must be true or false");
        }
        return value.getAsBoolean();
    }

    private static String text(JsonObject root, String key, String fallback) {
        JsonElement value = root.get(key);
        if (value == null) {
            return fallback;
        }
        if (!(value.isJsonPrimitive() && value.getAsJsonPrimitive().isString())) {
            throw new JsonParseException(key + " must be a string");
        }
        return value.getAsString();
    }

    private static UiStyle style(JsonObject root) {
        String id = text(root, "uiStyle", DEFAULTS.uiStyle().id());
        UiStyle style = UiStyle.byId(id);
        if (style == null) {
            throw new JsonParseException("Unknown uiStyle " + id);
        }
        return style;
    }

    private static String toJson(Values values) {
        JsonObject root = new JsonObject();
        root.addProperty("uiStyle", values.uiStyle().id());
        for (Feature feature : Feature.values()) {
            root.addProperty(feature.key, values.enabled(feature));
        }
        root.addProperty("apiBaseUrl", values.apiBaseUrl());
        root.addProperty("emotesUrl", values.emotesUrl());
        return new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(root) + "\n";
    }
}
