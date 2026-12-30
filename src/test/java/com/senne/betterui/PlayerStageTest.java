package com.senne.betterui;

import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.SheetGlyphInfo;
import java.util.function.Function;
import net.minecraft.SharedConstants;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerStageTest {
    private static final int CHAR = 6;

    private static Font font;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        FontSet glyphs = new Widths();
        font = new Font(location -> glyphs, false);
    }

    @Test
    void plainNameIsKeptOrCutAtTheEnd() {
        Component name = Component.literal("Alexandra");

        assertSame(name, PlayerStage.fit(font, name, "Alexandra", 9 * CHAR));
        assertEquals("Alex...", PlayerStage.fit(font, name, "Alexandra", 7 * CHAR).getString());
    }

    @Test
    void rankedNameGivesUpItsRankBeforeTheName() {
        Component name = Component.literal("[Owner] Alex");
        int whole = NameBadges.width(font, name);

        assertSame(name, PlayerStage.fit(font, name, "Alex", whole));
        FormattedText narrow = PlayerStage.fit(font, name, "Alex", 4 * CHAR);
        assertEquals("Alex", narrow.getString());
        assertTrue(NameBadges.width(font, (Component) narrow) <= 4 * CHAR);
    }

    private static final class Widths extends FontSet {
        private Widths() {
            super(null, ResourceLocation.withDefaultNamespace("default"));
        }

        @Override
        public GlyphInfo getGlyphInfo(int character, boolean filterFishyGlyphs) {
            return new GlyphInfo() {
                @Override
                public float getAdvance() {
                    return CHAR;
                }

                @Override
                public BakedGlyph bake(Function<SheetGlyphInfo, BakedGlyph> stitcher) {
                    throw new UnsupportedOperationException();
                }
            };
        }
    }
}
