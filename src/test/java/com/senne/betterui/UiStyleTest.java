package com.senne.betterui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.senne.betterui.ChatConfig.Feature;
import com.senne.betterui.ChatConfig.Values;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class UiStyleTest {
    private static final String URL = "https://example.com/emotes?a=1&b=2";
    private static final Values MIXED = new Values(false, true, URL, UiStyle.MODERN, false, true, false, true);

    @TempDir
    Path directory;

    private Path file;
    private Values original;

    @BeforeEach
    void rememberCurrentValues() {
        file = directory.resolve("betterui-client.json");
        original = ChatConfig.current();
    }

    @AfterEach
    void restoreCurrentValues() throws IOException {
        ChatConfig.set(directory.resolve("restore.json"), original);
    }

    @Test
    void defaultsAreMinecraftPlusWithEveryFeatureOn() {
        assertEquals(UiStyle.MINECRAFT_PLUS, ChatConfig.DEFAULTS.uiStyle());
        assertEquals(allFeatures(true), rawFeatures(ChatConfig.DEFAULTS));
    }

    @ParameterizedTest
    @CsvSource({"MODERN, modern", "MINECRAFT_PLUS, minecraft_plus", "VANILLA, vanilla"})
    void styleIsPersistedUnderItsLowercaseKey(UiStyle style, String key) throws IOException {
        ChatConfig.set(file, ChatConfig.DEFAULTS.withStyle(style));

        assertEquals(key, savedJson().get("uiStyle").getAsString());
        assertEquals(style, ChatConfig.parse("{\"uiStyle\":\"" + key + "\"}").uiStyle());
    }

    @ParameterizedTest
    @EnumSource(UiStyle.class)
    void everyValueSurvivesSavingAndLoading(UiStyle style) throws IOException {
        Values next = MIXED.withStyle(style);
        ChatConfig.set(file, next);

        assertEquals(next, ChatConfig.current());
        assertEquals(next, ChatConfig.load(file));
    }

    @Test
    void savingReplacesThePreviousFile() throws IOException {
        ChatConfig.set(file, MIXED.withStyle(UiStyle.MINECRAFT_PLUS));
        ChatConfig.set(file, ChatConfig.DEFAULTS);

        assertEquals(ChatConfig.DEFAULTS, ChatConfig.load(file));
    }

    @Test
    void fileFromBeforeStylesKeepsItsChoicesAndGetsTheNewDefaults() throws IOException {
        Files.writeString(file, "{\"chatHeads\":false,\"rankBadges\":false,\"emotesUrl\":\"" + URL + "\"}");

        assertEquals(new Values(false, false, URL, UiStyle.MINECRAFT_PLUS, true, true, true, true), ChatConfig.load(file));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"uiStyle\":\"fancy\"}",
            "{\"uiStyle\":\"\"}",
            "{\"uiStyle\":3}",
            "{\"uiStyle\":true}",
            "{\"uiStyle\":null}",
            "{\"uiStyle\":[\"vanilla\"]}",
            "{\"discordEmotes\":\"yes\"}",
            "{\"inlineImages\":1}",
            "{\"chatAnimations\":null}",
            "{\"replyBanners\":{}}"
    })
    void malformedValuesAreRejectedAndTheFileIsKept(String json) throws IOException {
        Files.writeString(file, json);

        assertThrows(JsonParseException.class, () -> ChatConfig.parse(json));
        assertEquals(ChatConfig.DEFAULTS, ChatConfig.load(file));
        assertEquals(json, Files.readString(file));
    }

    @ParameterizedTest
    @CsvSource({"MODERN, true, true", "MINECRAFT_PLUS, true, false", "VANILLA, false, false"})
    void styleDecidesOverridesAndModernLook(UiStyle style, boolean overrides, boolean modern) throws IOException {
        ChatConfig.set(file, ChatConfig.DEFAULTS.withStyle(style));

        assertEquals(style, ChatConfig.uiStyle());
        assertEquals(overrides, ChatConfig.overridesEnabled());
        assertEquals(modern, ChatConfig.modern());
        assertEquals(overrides ? allFeatures(true) : onlyTheUpdateCheck(), effectiveFeatures());
    }

    @ParameterizedTest
    @EnumSource(value = UiStyle.class, names = "VANILLA", mode = EnumSource.Mode.EXCLUDE)
    void customStylesUseTheRawChoices(UiStyle style) throws IOException {
        ChatConfig.set(file, MIXED.withStyle(style));

        assertEquals(rawFeatures(MIXED), effectiveFeatures());
    }

    @ParameterizedTest
    @EnumSource(value = UiStyle.class, names = "VANILLA", mode = EnumSource.Mode.EXCLUDE)
    void leavingVanillaRestoresTheRawChoices(UiStyle style) throws IOException {
        ChatConfig.set(file, MIXED.withStyle(style));
        ChatConfig.set(file, ChatConfig.current().withStyle(UiStyle.VANILLA));

        assertEquals(onlyTheUpdateCheck(), effectiveFeatures());
        assertEquals(rawFeatures(MIXED), rawFeatures(ChatConfig.current()));

        ChatConfig.set(file, ChatConfig.load(file).withStyle(style));

        assertEquals(MIXED.withStyle(style), ChatConfig.current());
        assertEquals(rawFeatures(MIXED), effectiveFeatures());
    }

    @ParameterizedTest
    @EnumSource(Feature.class)
    void togglingChangesOnlyThatFeature(Feature feature) {
        Map<Feature, Boolean> expected = rawFeatures(MIXED);
        expected.put(feature, !expected.get(feature));

        Values toggled = MIXED.toggled(feature);

        assertEquals(expected, rawFeatures(toggled));
        assertEquals(URL, toggled.emotesUrl());
        assertEquals(UiStyle.MODERN, toggled.uiStyle());
        assertEquals(MIXED, toggled.toggled(feature));
    }

    @ParameterizedTest
    @EnumSource(Feature.class)
    void enabledReadsTheMatchingFeature(Feature feature) {
        assertEquals(rawFeatures(MIXED).get(feature), MIXED.enabled(feature));
        assertFalse(ChatConfig.DEFAULTS.toggled(feature).enabled(feature));
    }

    @ParameterizedTest
    @EnumSource(Feature.class)
    void toggledFeatureIsPersistedAndApplied(Feature feature) throws IOException {
        ChatConfig.set(file, ChatConfig.DEFAULTS.toggled(feature));

        Map<Feature, Boolean> expected = allFeatures(true);
        expected.put(feature, false);
        assertEquals(expected, rawFeatures(ChatConfig.load(file)));
        // Without the check nothing can update by itself.
        expected.computeIfPresent(Feature.AUTO_UPDATE, (auto, on) -> on && feature != Feature.UPDATE_CHECK);
        assertEquals(expected, effectiveFeatures());
    }

    private JsonObject savedJson() throws IOException {
        return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
    }

    private static Map<Feature, Boolean> allFeatures(boolean enabled) {
        return features(enabled, enabled, enabled, enabled, enabled, enabled, enabled, enabled, enabled);
    }

    // The updates do not change the look of the game, so the vanilla style leaves them alone.
    private static Map<Feature, Boolean> onlyTheUpdateCheck() {
        return features(false, false, false, false, false, false, true, true, false);
    }

    private static Map<Feature, Boolean> rawFeatures(Values values) {
        return features(values.chatHeads(), values.rankBadges(), values.discordEmotes(), values.inlineImages(),
                values.chatAnimations(), values.replyBanners(), values.updateCheck(), values.autoUpdate(), values.menuAnimations());
    }

    private static Map<Feature, Boolean> effectiveFeatures() {
        return features(ChatConfig.chatHeads(), ChatConfig.rankBadges(), ChatConfig.discordEmotes(),
                ChatConfig.inlineImages(), ChatConfig.chatAnimations(), ChatConfig.replyBanners(), ChatConfig.updateCheck(),
                ChatConfig.autoUpdate(), ChatConfig.menuAnimations());
    }

    private static Map<Feature, Boolean> features(boolean chatHeads, boolean rankBadges, boolean discordEmotes,
            boolean inlineImages, boolean chatAnimations, boolean replyBanners, boolean updateCheck,
            boolean autoUpdate, boolean menuAnimations) {
        Map<Feature, Boolean> features = new EnumMap<>(Feature.class);
        features.put(Feature.CHAT_HEADS, chatHeads);
        features.put(Feature.RANK_BADGES, rankBadges);
        features.put(Feature.DISCORD_EMOTES, discordEmotes);
        features.put(Feature.INLINE_IMAGES, inlineImages);
        features.put(Feature.CHAT_ANIMATIONS, chatAnimations);
        features.put(Feature.REPLY_BANNERS, replyBanners);
        features.put(Feature.UPDATE_CHECK, updateCheck);
        features.put(Feature.AUTO_UPDATE, autoUpdate);
        features.put(Feature.MENU_ANIMATIONS, menuAnimations);
        return features;
    }
}
