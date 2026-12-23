package com.senne.betterui;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class TabTest {

    @Test
    void idsKeepTheirDisplayOrder() {
        assertEquals(List.of("overview", "today", "events", "progress", "limits", "lagwatch"),
                Arrays.stream(Tab.values()).map(Tab::id).toList());
    }

    @ParameterizedTest
    @CsvSource({
            "OVERVIEW, Overview",
            "TODAY, Today",
            "EVENTS, Events",
            "PROGRESS, Progress",
            "LIMITS, Limits & RTP",
            "LAGWATCH, LagWatch"
    })
    void hasReadableLabel(Tab tab, String label) {
        assertEquals(label, tab.label());
    }

    @ParameterizedTest
    @EnumSource(Tab.class)
    void parsesItsOwnId(Tab tab) {
        assertSame(tab, Tab.parse(tab.id()));
    }

    @ParameterizedTest
    @CsvSource({"ToDay, TODAY", "EVENTS, EVENTS", "Progress, PROGRESS", "lImItS, LIMITS", "LagWatch, LAGWATCH"})
    void parsesIdsCaseInsensitively(String id, Tab expected) {
        assertSame(expected, Tab.parse(id));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "unknown", "todays", "event", "eventss", " events", "events ", "rtp", "Limits & RTP", "3"})
    void fallsBackToOverviewForAnythingElse(String id) {
        assertSame(Tab.OVERVIEW, Tab.parse(id));
    }
}
