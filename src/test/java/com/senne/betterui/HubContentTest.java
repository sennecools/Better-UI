package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class HubContentTest {
    @Test
    void usageWarnsNearTheCapAndTurnsRedAtTheCap() {
        assertEquals(UiPalette.GREEN, HubContent.usageColor(0.79));
        assertEquals(UiPalette.ORANGE, HubContent.usageColor(0.8));
        assertEquals(UiPalette.ORANGE, HubContent.usageColor(0.99));
        assertEquals(UiPalette.RED, HubContent.usageColor(1));
    }

    @Test
    void serverHealthGoesFromGreenThroughOrangeToRed() {
        assertEquals(UiPalette.GREEN, HubContent.tpsColor(18));
        assertEquals(UiPalette.ORANGE, HubContent.tpsColor(17.9));
        assertEquals(UiPalette.RED, HubContent.tpsColor(14.9));
        assertEquals(UiPalette.GREEN, HubContent.msptColor(39.9));
        assertEquals(UiPalette.ORANGE, HubContent.msptColor(50));
        assertEquals(UiPalette.RED, HubContent.msptColor(50.1));
    }
}
