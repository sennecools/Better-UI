package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class HubContentTest {
    @Test
    void usageStaysCyanUntilTheCapTurnsItRed() {
        assertEquals(UiPalette.CYAN, HubContent.usageColor(0));
        assertEquals(UiPalette.CYAN, HubContent.usageColor(0.99));
        assertEquals(UiPalette.RED, HubContent.usageColor(1));
        assertEquals(UiPalette.RED, HubContent.usageColor(1.2));
    }

    @Test
    void serverHealthIsNeutralUntilItTurnsRed() {
        assertEquals(UiPalette.TEXT, HubContent.tpsColor(18));
        assertEquals(UiPalette.MUTED, HubContent.tpsColor(17.9));
        assertEquals(UiPalette.MUTED, HubContent.tpsColor(15));
        assertEquals(UiPalette.RED, HubContent.tpsColor(14.9));
        assertEquals(UiPalette.TEXT, HubContent.msptColor(39.9));
        assertEquals(UiPalette.MUTED, HubContent.msptColor(40));
        assertEquals(UiPalette.MUTED, HubContent.msptColor(50));
        assertEquals(UiPalette.RED, HubContent.msptColor(50.1));
    }
}
