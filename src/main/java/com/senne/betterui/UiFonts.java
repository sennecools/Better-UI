package com.senne.betterui;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Function;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;

/** Picks the font of the current style; measure and draw with the same selected font. */
public final class UiFonts {
    private static final ResourceLocation MODERN = ResourceLocation.fromNamespaceAndPath("betterui", "modern");
    private static final Map<Font, Font> ROUTED = new WeakHashMap<>();

    private UiFonts() {
    }

    public static Font select(Font original) {
        if (!ChatConfig.modern() || original.fonts instanceof RoutedFonts) {
            return original;
        }
        return ROUTED.computeIfAbsent(original, UiFonts::routed);
    }

    public static ResourceLocation route(ResourceLocation original) {
        return ChatConfig.modern() && Style.DEFAULT_FONT.equals(original) ? MODERN : original;
    }

    private static Font routed(Font original) {
        return new Font(new RoutedFonts(original.fonts), original.filterFishyGlyphs);
    }

    /** Routes on every lookup, so a font that is still held follows resource reloads and style changes. */
    private record RoutedFonts(Function<ResourceLocation, FontSet> fonts) implements Function<ResourceLocation, FontSet> {
        @Override
        public FontSet apply(ResourceLocation id) {
            return fonts.apply(route(id));
        }
    }
}
