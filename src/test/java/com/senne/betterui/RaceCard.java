package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.senne.betterui.HubLayout.Rect;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.client.gui.GuiGraphics;

/** Draws the race of a card without models, on a canvas that only accepts a clip to exactly its box. */
final class RaceCard implements BiConsumer<GuiGraphics, Rect>, RaceView.Scene {
    final List<Rect> boxes = new ArrayList<>();
    private final List<Rect> tracks = new ArrayList<>();
    private int pigs;

    @Override
    public void accept(GuiGraphics g, Rect box) {
        tracks.clear();
        pigs = 0;
        RaceView.preview(new ViewCanvas(box), box, this, false, 0);
        assertEquals(box.height() < 48 ? 2 : 4, pigs);
        assertEquals(pigs, tracks.size());
        assertEquals(box.y(), tracks.getFirst().y());
        assertEquals(box.bottom(), tracks.getLast().bottom());
        tracks.forEach(track -> assertEquals(track, track.intersect(box)));
        boxes.add(box);
    }

    @Override
    public void track(GuiGraphics g, Rect area, int grass) {
        tracks.add(area);
    }

    @Override
    public void pig(GuiGraphics g, float left, float bottom, float size, int color, float position) {
        pigs++;
    }
}
