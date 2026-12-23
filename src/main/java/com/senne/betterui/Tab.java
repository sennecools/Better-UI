package com.senne.betterui;

import java.util.Locale;

public enum Tab {
    OVERVIEW("Overview"),
    TODAY("Today"),
    EVENTS("Events"),
    PROGRESS("Progress"),
    LIMITS("Limits & RTP"),
    LAGWATCH("LagWatch");

    private final String id = name().toLowerCase(Locale.ROOT);
    private final String label;

    Tab(String label) {
        this.label = label;
    }

    public String id() {
        return id;
    }

    public String label() {
        return label;
    }

    public static Tab parse(String id) {
        for (Tab tab : values()) {
            if (tab.id.equalsIgnoreCase(id)) {
                return tab;
            }
        }
        return OVERVIEW;
    }
}
