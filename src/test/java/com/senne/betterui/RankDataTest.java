package com.senne.betterui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;

class RankDataTest {

    @Test
    void missingLuckPermsHasNoSection() {
        assertFalse(Bridge.snapshot(null).has("rank"));
    }
}
