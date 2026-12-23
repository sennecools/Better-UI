package com.senne.betterui;

import java.util.Locale;
import org.jetbrains.annotations.Nullable;

/** How far Better-UI changes the look of the game. */
public enum UiStyle {
    MODERN,
    MINECRAFT_PLUS,
    VANILLA;

    /** The name in the config file. */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    @Nullable
    static UiStyle byId(String id) {
        for (UiStyle style : values()) {
            if (style.id().equals(id)) {
                return style;
            }
        }
        return null;
    }
}
