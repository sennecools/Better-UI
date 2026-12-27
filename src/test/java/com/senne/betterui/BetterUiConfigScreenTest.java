package com.senne.betterui;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BetterUiConfigScreenTest {
    private static final ChatConfig.Values MIXED = new ChatConfig.Values(
            true, false, "https://example.com/emotes", UiStyle.MODERN, false, true, false, true);

    private final List<ChatConfig.Values> saved = new ArrayList<>();

    @Test
    void openingTheScreenDoesNotSave() {
        BetterUiConfigScreen.State state = state(MIXED);
        assertEquals(MIXED, state.values());
        assertEquals(List.of(), saved);
    }

    @Test
    void everyStyleTransitionSavesOnceAndKeepsTheOtherPreferences() {
        for (UiStyle from : UiStyle.values()) {
            for (UiStyle to : UiStyle.values()) {
                if (from == to) {
                    continue;
                }
                saved.clear();
                BetterUiConfigScreen.State state = state(withStyle(from));
                state.select(to);
                assertEquals(withStyle(to), state.values(), from + " to " + to);
                assertEquals(List.of(withStyle(to)), saved, from + " to " + to);
            }
        }
    }

    @Test
    void returningFromVanillaRestoresTheIndividualPreferences() {
        BetterUiConfigScreen.State state = state(MIXED);
        state.select(UiStyle.VANILLA);
        state.select(UiStyle.MINECRAFT_PLUS);
        state.select(UiStyle.MODERN);
        assertEquals(MIXED, state.values());
        assertEquals(List.of(withStyle(UiStyle.VANILLA), withStyle(UiStyle.MINECRAFT_PLUS), MIXED), saved);
    }

    @Test
    void eachToggleFlipsOnlyItsOwnPreferenceAndSavesEveryChange() {
        for (ChatConfig.Feature feature : ChatConfig.Feature.values()) {
            saved.clear();
            BetterUiConfigScreen.State state = state(MIXED);
            ChatConfig.Values flipped = flipped(feature);
            state.toggle(feature);
            assertEquals(flipped, state.values(), feature.name());
            assertEquals(List.of(flipped), saved, feature.name());
            state.toggle(feature);
            assertEquals(MIXED, state.values(), feature.name());
            assertEquals(List.of(flipped, MIXED), saved, feature.name());
        }
    }

    @Test
    void stylesAndTogglesAccumulate() {
        BetterUiConfigScreen.State state = state(MIXED);
        state.toggle(ChatConfig.Feature.CHAT_HEADS);
        state.select(UiStyle.MINECRAFT_PLUS);
        state.toggle(ChatConfig.Feature.REPLY_BANNERS);
        ChatConfig.Values expected = new ChatConfig.Values(
                false, false, MIXED.emotesUrl(), UiStyle.MINECRAFT_PLUS, false, true, false, false);
        assertEquals(expected, state.values());
        assertEquals(3, saved.size());
        assertEquals(expected, saved.getLast());
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"320, 240, 15", "427, 240, 15", "480, 270, 18", "640, 360, 28", "960, 540, 28", "1920, 1080, 28"})
    void theNotificationsComeFirstAndEveryRowFits(int width, int height, int rowHeight) {
        BetterUiConfigScreen.Layout layout = BetterUiConfigScreen.Layout.of(width, height);
        List<HubLayout.Rect> rows = new ArrayList<>(List.of(layout.notices()));
        for (ChatConfig.Feature feature : ChatConfig.Feature.values()) {
            rows.add(layout.feature(feature));
        }

        int top = layout.rows().y();
        for (HubLayout.Rect row : rows) {
            assertEquals(new HubLayout.Rect(layout.rows().x(), top, layout.rows().width(), rowHeight), row);
            top = row.bottom();
        }
        assertEquals(layout.rows().bottom(), top);
        assertTrue(layout.styles().bottom() < layout.rows().y());
        assertTrue(layout.rows().bottom() < layout.done().y());
        assertTrue(layout.done().bottom() < layout.panel().bottom());
        HubLayout.Rect screen = new HubLayout.Rect(0, 0, width, height);
        assertEquals(layout.panel(), layout.panel().intersect(screen));
    }

    private BetterUiConfigScreen.State state(ChatConfig.Values initial) {
        return new BetterUiConfigScreen.State(saved::add, initial);
    }

    private static ChatConfig.Values withStyle(UiStyle style) {
        return new ChatConfig.Values(true, false, MIXED.emotesUrl(), style, false, true, false, true);
    }

    private static ChatConfig.Values flipped(ChatConfig.Feature feature) {
        return new ChatConfig.Values(
                feature != ChatConfig.Feature.CHAT_HEADS,
                feature == ChatConfig.Feature.RANK_BADGES,
                MIXED.emotesUrl(),
                UiStyle.MODERN,
                feature == ChatConfig.Feature.DISCORD_EMOTES,
                feature != ChatConfig.Feature.INLINE_IMAGES,
                feature == ChatConfig.Feature.CHAT_ANIMATIONS,
                feature != ChatConfig.Feature.REPLY_BANNERS,
                "",
                feature != ChatConfig.Feature.UPDATE_CHECK);
    }
}
