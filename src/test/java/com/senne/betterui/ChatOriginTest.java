package com.senne.betterui;

import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ChatOriginTest {
    @ParameterizedTest
    @CsvSource({
            "'[ATM10] [Owner] Steve  1536h', atm10",
            "'[All The Mods 10] Steve', atm10",
            "'[ATMons] Alex', mons",
            "'[Mons] Alex', mons",
            "'[All The Mons] Alex', mons"})
    void theTagOfTheOwnNameGivesTheIconOfThatServer(String tabName, String icon) {
        assertEquals(icon, ChatOrigin.of(Component.literal(tabName)).icon());
    }

    @ParameterizedTest
    @ValueSource(strings = {"Steve", "[Owner] Steve", "[Survival] Steve", "[Discord] Steve", "ATM10 Steve"})
    void aNameWithoutAKnownTagLeavesTheServerUnknown(String tabName) {
        assertNull(ChatOrigin.of(Component.literal(tabName)));
    }

    @Test
    void anOlderServerWithColouredTagsIsStillKnown() {
        assertEquals("mons", ChatOrigin.of(ColoredText.parse("&8[Mons] &r&6[Tertium] &fZuri&7  64h")).icon());
    }

    @Test
    void withoutAGameTheServerIsUnknown() {
        assertNull(ChatOrigin.local());
    }
}
