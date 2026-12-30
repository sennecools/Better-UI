package com.senne.betterui;

import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.FormattedCharSink;
import org.jetbrains.annotations.Nullable;

/** A chat line of the server's "Name reached Level N": an experience bottle in front of the text in its own colours. */
public record LevelLine(FormattedCharSequence text, boolean first) implements ChatLine {
    private static final int ICON_SIZE = 9;
    static final int ADVANCE = ICON_SIZE + 2;
    private static final Pattern MESSAGE = Pattern.compile("(?<name>\\.?[A-Za-z0-9_]{1,16}) reached (?<level>Level \\d{1,6})!?");
    private static final ResourceLocation ICON = ResourceLocation.withDefaultNamespace("textures/item/experience_bottle.png");

    /** The lines of a level-up message, or none for any other message. */
    static List<LevelLine> lines(Component message, int maxWidth, StringSplitter splitter, boolean colors) {
        Matcher level = MESSAGE.matcher(message.getString());
        if (!level.matches() || maxWidth <= ADVANCE) {
            return List.of();
        }
        Component text = Component.empty()
                .append(colored(level.group("name"), 0xFFFFFF, colors))
                .append(colored(" reached ", 0xAAAAAA, colors))
                .append(colored(level.group("level"), 0xFFC23D, colors));
        List<LevelLine> lines = new ArrayList<>();
        splitter.splitLines(text, maxWidth - ADVANCE, Style.EMPTY, (line, continued) ->
                lines.add(new LevelLine(Language.getInstance().getVisualOrder(line), lines.isEmpty())));
        return lines;
    }

    private static Component colored(String text, int color, boolean colors) {
        return Component.literal(text).withStyle(colors ? Style.EMPTY.withColor(color) : Style.EMPTY);
    }

    @Override
    public boolean accept(FormattedCharSink sink) {
        return text.accept(sink);
    }

    @Override
    public int draw(GuiGraphics graphics, Font font, int x, int y, int alpha, TextDrawer drawer) {
        if (first) {
            graphics.setColor(1, 1, 1, alpha / 255F);
            RenderSystem.enableBlend();
            graphics.blit(ICON, x, y - 1, ICON_SIZE, ICON_SIZE, 0, 0, 16, 16, 16, 16);
            graphics.setColor(1, 1, 1, 1);
        }
        drawer.draw(text, x + ADVANCE);
        return x + width(UiFonts.select(font).getSplitter());
    }

    @Override
    public int width(StringSplitter splitter) {
        return ADVANCE + (int) Math.ceil(splitter.stringWidth(text));
    }

    @Override
    @Nullable
    public Style styleAt(StringSplitter splitter, int x) {
        return x < ADVANCE ? null : splitter.componentStyleAtWidth(text, x - ADVANCE);
    }
}
