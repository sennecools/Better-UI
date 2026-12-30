package com.senne.betterui;

import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/** The event at the top of the screen: its announcement, and a bar that is the time left with a box that folds out below. */
@EventBusSubscriber(modid = "betterui", value = Dist.CLIENT)
public final class EventOverlay {
    private static final int WIDTH = 206;
    private static final int TOP = 5;
    private static final int FRAME = 26;
    /** Where the closed bar ends. */
    static final int BAR_BOTTOM = TOP + FRAME;
    private static final int BAR_X = 6;
    private static final int BAR_Y = 3;
    private static final int BAR_HEIGHT = 20;
    private static final int PANEL_X = 9;
    private static final int PANEL_Y = 2;
    private static final int PANEL_CLOSED = 21;
    private static final int BODY_X = 17;
    private static final int BODY_Y = 25;
    private static final int TITLE_X = 33;
    private static final int TEXT_Y = 9;
    private static final int TEXT_RIGHT = 9;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int PULSE = 0xFFFFFF55;
    private static final int COUNT = 0xFF5555;
    private static final int LINE = 10;
    private static final int MOST_TASK_LINES = 3;
    // Turns the gold of the vanilla sprite into the red of the last seconds.
    private static final float[] RED = {1.12F, 0.44F, 1.43F};
    private static final ResourceLocation FRAME_SPRITE =
            ResourceLocation.withDefaultNamespace("advancements/challenge_frame_obtained");

    private static final EventHudState STATE = new EventHudState();

    private EventOverlay() {
    }

    static void receive(EventHudData data) {
        STATE.receive(data, Util.getMillis());
    }

    /** How many GUI pixels real boss bars move down now. */
    public static int bossBarOffset(int guiWidth) {
        long now = Util.getMillis();
        float reserve = STATE.reserve(now);
        if (reserve <= 0) {
            return 0;
        }
        int panel = panelHeight(now, width(guiWidth));
        return Math.round(reserve * (TOP + Math.max(FRAME, panel == 0 ? 0 : PANEL_Y + panel)));
    }

    @SubscribeEvent
    static void onRegisterLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.BOSS_OVERLAY, ResourceLocation.fromNamespaceAndPath("betterui", "event"),
                (g, delta) -> render(g));
    }

    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        STATE.clear();
    }

    private static void render(GuiGraphics g) {
        Minecraft minecraft = Minecraft.getInstance();
        EventHudData data = STATE.data();
        // The player list covers this place.
        if (data == null || minecraft.options.hideGui || minecraft.options.keyPlayerList.isDown()) {
            return;
        }
        long now = Util.getMillis();
        EventHudState.Count count = STATE.count(now);
        if (count != null) {
            count(g, minecraft.font, count);
        }
        int width = width(g.guiWidth());
        int x = (g.guiWidth() - width) / 2;
        float intro = STATE.intro(now);
        if (intro >= 0) {
            boolean lands = STATE.hasBar();
            EventIntro.draw(g, data, intro, lands ? x + FRAME / 2 : -1, lands ? TOP + FRAME / 2 : -1);
        }
        EventHudState.Bar bar = STATE.bar(now);
        if (bar != null) {
            draw(g, minecraft.font, data, bar, panelHeight(now, width), x, width);
        }
    }

    private static void draw(GuiGraphics g, Font font, EventHudData data, EventHudState.Bar bar, int panel, int x,
            int width) {
        if (panel > 0) {
            NoticeArt.box(g, "advancements/title_box", x + PANEL_X, TOP + PANEL_Y, width - 2 * BAR_X, panel);
        }
        int full = FRAME + Math.round((width - FRAME - BAR_X) * bar.roll());
        if (bar.roll() > 0) {
            NoticeArt.box(g, "advancements/title_box", x + BAR_X, TOP + BAR_Y, full, BAR_HEIGHT);
            timeLeft(g, bar, x + BAR_X, full);
        }
        if (bar.roll() > 0.97F) {
            int right = x + width - TEXT_RIGHT;
            int timeWidth = font.width(bar.time());
            String title = Ui.fit(font, data.title(), right - timeWidth - 5 - x - TITLE_X);
            g.drawString(font, title, x + TITLE_X, TOP + TEXT_Y, WHITE);
            g.drawString(font, bar.time(), right - timeWidth, TOP + TEXT_Y,
                    FastColor.ARGB32.lerp(bar.pulse(), WHITE, PULSE));
        }
        if (bar.body() && levelFold(data, bar.briefing(), width) == 0) {
            body(g, font, data, bar, x + BODY_X, bodyWidth(width));
        }
        icon(g, data.icon(), bar, x);
    }

    // Someone who saw no announcement or has no bar reads the task first; a ranking has nothing else to tell then.
    private static void body(GuiGraphics g, Font font, EventHudData data, EventHudState.Bar bar, int x, int width) {
        int y = TOP + BODY_Y;
        if (bar.briefing()) {
            for (String line : task(font, data, width)) {
                g.drawString(font, line, x, y, WHITE);
                y += LINE;
            }
            if (data.kind().equals("ranking")) {
                return;
            }
        }
        EventDetails.draw(g, data, x, y, width, bar.flash(), bar.finish());
    }

    private static int bodyHeight(EventHudData data, boolean briefing, int width) {
        if (!briefing) {
            return EventDetails.height(data, width);
        }
        int task = task(Minecraft.getInstance().font, data, width).size() * LINE;
        return data.kind().equals("ranking") ? LINE + task : task + EventDetails.height(data, width);
    }

    // The details of a question, and of a list without targets, already have the task in them.
    private static List<String> task(Font font, EventHudData data, int width) {
        boolean told = data.kind().equals("trivia") || data.kind().equals("finish") && data.targets().isEmpty();
        return told ? List.of() : Ui.wrap(font, data.task(), width, MOST_TASK_LINES);
    }

    // Where and as large as the game's own titles, which the server leaves out for this client.
    private static void count(GuiGraphics g, Font font, EventHudState.Count count) {
        String text = Integer.toString(count.second());
        float land = (float) NoticeArt.outc(count.since() / 0.25);
        float seen = Math.clamp((1 - count.since()) / 0.2F, 0.1F, 1);
        float scale = 4 * (1.4F - 0.4F * land);
        g.pose().pushPose();
        g.pose().translate(g.guiWidth() / 2F, g.guiHeight() / 2F - 24, 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(font, text, -font.width(text) / 2, -4, (int) (seen * 255) << 24 | COUNT);
        g.pose().popPose();
    }

    private static void timeLeft(GuiGraphics g, EventHudState.Bar bar, int x, int full) {
        int filled = Math.round(full * bar.fill());
        if (filled <= 0) {
            return;
        }
        g.enableScissor(x, TOP, x + filled, TOP + FRAME);
        if (bar.last()) {
            g.setColor(RED[0], RED[1], RED[2], 1);
        }
        NoticeArt.box(g, "advancements/box_obtained", x, TOP + BAR_Y, full, BAR_HEIGHT);
        g.setColor(1, 1, 1, 1);
        g.disableScissor();
    }

    private static void icon(GuiGraphics g, String item, EventHudState.Bar bar, int x) {
        if (bar.icon() <= 0.02F) {
            return;
        }
        int cx = x + FRAME / 2;
        int cy = TOP + FRAME / 2 - Math.round(bar.hop() * 3);
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0);
        g.pose().scale(bar.icon(), bar.icon(), 1);
        g.blitSprite(FRAME_SPRITE, -FRAME / 2, -FRAME / 2, FRAME, FRAME);
        g.pose().popPose();
        NoticeArt.item(g, "{count:1,id:\"" + item + "\"}", cx, cy, bar.icon() * (1 + bar.hop() * 0.25F));
    }

    private static int width(int guiWidth) {
        return Math.min(WIDTH, guiWidth - 4);
    }

    private static int bodyWidth(int width) {
        return width - BODY_X - TEXT_RIGHT;
    }

    // From the top of the box, which starts behind the bar, to its lower edge; 0 while it is folded in.
    private static int panelHeight(long now, int width) {
        float out = STATE.panel(now, (data, briefing) -> Math.round(
                foldOut(data, briefing, width) * (1 - levelFold(data, briefing, width))));
        return out <= 0 ? 0 : PANEL_CLOSED + Math.round(out);
    }

    private static int foldOut(EventHudData data, boolean briefing, int width) {
        return bodyHeight(data, briefing, bodyWidth(width)) + BODY_Y - PANEL_Y - PANEL_CLOSED;
    }

    // Measured with the box fully out, so it does not start to open below a level-up either.
    private static float levelFold(EventHudData data, boolean briefing, int width) {
        return LevelUpOverlay.foldsEvent(TOP + PANEL_Y + PANEL_CLOSED + foldOut(data, briefing, width));
    }
}
