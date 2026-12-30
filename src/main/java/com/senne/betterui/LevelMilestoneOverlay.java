package com.senne.betterui;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Matrix4f;

/** What a milestone adds to the level-up: the ribbon, one framed card per reward and the fireworks on screen. */
final class LevelMilestoneOverlay {
    static final int CARD_HEIGHT = 28;
    static final int CARD_MIN = 86;
    static final int CARD_MAX = 128;
    static final int GAP = 6;
    /** The width of the card that says how many rewards are not shown. */
    static final int MORE_WIDTH = 30;

    private static final int FRAME = 26;
    private static final int TEXT_X = 29;
    private static final String RIBBON = "MILESTONE";
    private static final int WHITE = 0xFFFFFF;
    private static final int GOLD = 0xFFD257;
    private static final ResourceLocation FRAME_SPRITE =
            ResourceLocation.withDefaultNamespace("advancements/challenge_frame_obtained");
    private static final ResourceLocation[] SPARKS = new ResourceLocation[8];

    static {
        for (int i = 0; i < SPARKS.length; i++) {
            SPARKS[i] = ResourceLocation.withDefaultNamespace("textures/particle/spark_" + i + ".png");
        }
    }

    // In mock-up pixels from the middle of the title; delay in seconds after the new level lands.
    private static final List<Burst> BIG = List.of(
            burst(0.05F, -420, -40, 190, 46, 0),
            burst(0.3F, 420, -60, 200, 46, 1),
            burst(0.95F, -320, -120, 160, 46, 2),
            burst(1.25F, 330, 70, 170, 46, 3),
            burst(2.0F, -450, 100, 170, 46, 4),
            burst(2.3F, 440, -110, 180, 46, 5));
    private static final List<Burst> SMALL = List.of(burst(0.05F, 0, -40, 150, 30, 0));
    private static final float BURST_SECONDS = 1.5F;

    enum Kind {
        COINS, CLAIM, FORCE_LOAD, HOMES, COSMETIC
    }

    record Card(Kind kind, String title, String detail) {
    }

    /** How many cards are drawn and how many rewards the last small card stands for. */
    record Row(int shown, int more) {
        int width(int cardWidth) {
            int cards = shown * cardWidth + Math.max(0, shown - 1) * GAP;
            return more == 0 ? cards : cards + (shown > 0 ? GAP : 0) + MORE_WIDTH;
        }
    }

    /** One burst; each spark is its direction and how far it flies. */
    record Burst(float delay, float x, float y, int color, float[][] sparks) {
    }

    private LevelMilestoneOverlay() {
    }

    static void draw(GuiGraphics g, Font font, int cx, int cy, float unit, LevelUpQueue.Notice notice,
            LevelPalette palette, float t, float alpha) {
        if (!notice.milestone() || alpha <= 0) {
            return;
        }
        float screen = (float) Minecraft.getInstance().getWindow().getGuiScale();
        // A card pixel is three mock-up pixels, rounded to whole screen pixels so the sprites stay sharp.
        float pixel = Math.max(1, Math.round(3 * unit * screen)) / screen;
        float leave = LevelUpMotion.clamp((1 - alpha) / 0.6F);
        ribbon(g, font, cx, cy - 138 * unit, pixel, Math.max(1, Math.round(4 * unit * screen)) / screen, palette, t,
                leave);
        rewards(g, font, cx, cy + 138 * unit, pixel, notice, t, leave);
    }

    static void fireworks(GuiGraphics g, Font font, int cx, int cy, float unit, LevelUpQueue.Notice notice,
            LevelPalette palette, float t, float alpha) {
        List<Burst> bursts = bursts(notice);
        if (bursts.isEmpty() || alpha <= 0) {
            return;
        }
        float spread = unit * Math.min(1, g.guiWidth() / (1140 * unit));
        Matrix4f pose = g.pose().last().pose();
        for (Burst burst : bursts) {
            float since = t - LevelUpMotion.SLAM - burst.delay();
            if (since <= 0 || since >= BURST_SECONDS) {
                continue;
            }
            float u = since / BURST_SECONDS;
            float seen = alpha * (1 - Math.max(0, u - 0.6F) / 0.4F);
            // The game's text shader drops anything fainter.
            if (seen < 0.1F) {
                continue;
            }
            float rest = 1 - Math.min(1, u * 1.5F);
            float out = 1 - rest * rest * rest;
            VertexConsumer buffer = g.bufferSource()
                    .getBuffer(RenderType.text(SPARKS[Math.min(7, (int) ((1 - u) * 8))]));
            for (int i = 0; i < burst.sparks().length; i++) {
                float[] spark = burst.sparks()[i];
                float x = cx + burst.x() * spread + (float) Math.cos(spark[0]) * spark[1] * out * unit;
                float y = cy + burst.y() * unit
                        + ((float) Math.sin(spark[0]) * spark[1] * out + u * u * 110) * unit;
                float half = (i % 4 == 0 ? 16 : 12) * unit;
                int rgb = i % 4 == 3 ? palette.light() : palette.color(burst.color() + i % 4);
                int color = (int) (LevelUpMotion.clamp(seen) * 255) << 24 | rgb & WHITE;
                vertex(buffer, pose, x - half, y - half, 0, 0, color);
                vertex(buffer, pose, x - half, y + half, 0, 1, color);
                vertex(buffer, pose, x + half, y + half, 1, 1, color);
                vertex(buffer, pose, x + half, y - half, 1, 0, color);
            }
        }
        g.flush();
    }

    /** Big on every major level, one small burst on other milestones, nothing for a player who hides fireworks. */
    static List<Burst> bursts(LevelUpQueue.Notice notice) {
        LevelUpQueue.Rewards rewards = notice.rewards();
        if (rewards == null || !rewards.fireworks()) {
            return List.of();
        }
        return notice.major() ? BIG : SMALL;
    }

    static List<Card> cards(LevelUpQueue.Rewards rewards, List<LevelUpQueue.Unlock> unlocks) {
        List<Card> cards = new ArrayList<>();
        if (rewards.coins() > 0) {
            String amount = GameData.amount(rewards.coins(), rewards.coinDecimals());
            if (!amount.isEmpty()) {
                cards.add(new Card(Kind.COINS, amount, amount.equals("1") ? "coin" : "coins"));
            }
        }
        if (rewards.claimChunks() > 0) {
            cards.add(new Card(Kind.CLAIM, plus(rewards.claimChunks(), "chunk"), "to claim"));
        }
        if (rewards.forceLoadChunks() > 0) {
            cards.add(new Card(Kind.FORCE_LOAD, plus(rewards.forceLoadChunks(), "chunk"), "force load"));
        }
        if (rewards.homes() > 0) {
            cards.add(new Card(Kind.HOMES, plus(rewards.homes(), "home"), "for /home"));
        }
        for (LevelUpQueue.Unlock unlock : unlocks) {
            cards.add(new Card(Kind.COSMETIC, unlock.name(), "new " + unlock.label().toLowerCase(Locale.ROOT)));
        }
        return cards;
    }

    /** Cosmetics the server counted but did not name. */
    static int unnamed(LevelUpQueue.Rewards rewards, List<LevelUpQueue.Unlock> unlocks) {
        return Math.max(0, rewards.unlockCount() - unlocks.size());
    }

    static int cardWidth(int widestText) {
        return Math.clamp(TEXT_X + widestText + 5, CARD_MIN, CARD_MAX);
    }

    static Row row(int cards, int unnamed, int cardWidth, int room) {
        Row all = new Row(cards, 0);
        if (unnamed == 0 && all.width(cardWidth) <= room) {
            return all;
        }
        int shown = Math.clamp((room - MORE_WIDTH) / (cardWidth + GAP), 0, cards);
        return new Row(shown, cards - shown + unnamed);
    }

    private static String plus(long amount, String thing) {
        return "+" + String.format(Locale.ROOT, "%,d", amount) + " " + thing + (amount == 1 ? "" : "s");
    }

    private static void ribbon(GuiGraphics g, Font font, int cx, float top, float pixel, float textSize,
            LevelPalette palette, float t, float leave) {
        float open = LevelUpMotion.clamp((t - LevelUpMotion.SLAM - 0.25F) / 0.35F);
        if (open <= 0) {
            return;
        }
        float scale = textSize / pixel;
        float full = font.width(RIBBON) * scale + 22;
        int half = Math.round(full * LevelUpMotion.back(open, 1.4F) * (1 - leave) / 2);
        if (half <= 5) {
            return;
        }
        int color = palette.primary() & WHITE;
        g.pose().pushPose();
        g.pose().translate(cx, top, 0);
        g.pose().scale(pixel, pixel, 1);
        int tail = shade(color, 0, 0.5F);
        g.fill(-half - 6, 4, -half, 17, tail);
        g.fill(half, 4, half + 6, 17, tail);
        g.fill(-half - 1, -1, half + 1, 15, 0xFF000000 | palette.dark() & WHITE);
        g.fill(-half, 0, half, 8, shade(color, WHITE, 0.12F));
        g.fill(-half, 8, half, 14, shade(color, 0, 0.22F));
        if (open >= 1 && leave == 0) {
            g.pose().translate(0.5F, 2, 0);
            g.pose().scale(scale, scale, 1);
            g.drawString(font, RIBBON, -font.width(RIBBON) / 2, 0, 0xFF000000 | WHITE);
        }
        g.pose().popPose();
    }

    private static int shade(int from, int to, float amount) {
        return 0xFF000000 | FastColor.ARGB32.lerp(amount, 0xFF000000 | from, 0xFF000000 | to) & WHITE;
    }

    private static void rewards(GuiGraphics g, Font font, int cx, float middle, float pixel,
            LevelUpQueue.Notice notice, float t, float leave) {
        LevelUpQueue.Rewards rewards = notice.rewards();
        List<Card> cards = cards(rewards, notice.unlocks());
        int widest = 0;
        for (Card card : cards) {
            widest = Math.max(widest, Math.max(font.width(card.title()), font.width(card.detail())));
        }
        int width = cardWidth(widest);
        Row row = row(cards.size(), unnamed(rewards, notice.unlocks()), width, (int) ((g.guiWidth() - 8) / pixel));
        float left = cx - row.width(width) * pixel / 2;
        for (int i = 0; i < row.shown(); i++) {
            float size = pop(t, i) * (1 - leave);
            if (size <= 0.05F) {
                continue;
            }
            float since = t - LevelUpMotion.SLAM - 0.6F - i * 0.2F;
            float flash = since > 0 ? Math.max(0, 1 - since / 0.3F) : 0;
            pushCard(g, left + (i * (width + GAP) + width / 2F) * pixel, middle, pixel * size, width);
            card(g, font, cards.get(i), width, flash);
            g.pose().popPose();
        }
        float size = row.more() > 0 ? pop(t, row.shown()) * (1 - leave) : 0;
        if (size > 0.05F) {
            float at = row.width(width) - MORE_WIDTH / 2F;
            pushCard(g, left + at * pixel, middle, pixel * size, MORE_WIDTH);
            NoticeArt.box(g, "advancements/title_box", 0, 0, MORE_WIDTH, CARD_HEIGHT);
            String more = "+" + row.more();
            g.drawString(font, more, (MORE_WIDTH - font.width(more)) / 2, 10, 0xFF000000 | GOLD);
            g.pose().popPose();
        }
    }

    private static float pop(float t, int place) {
        float since = t - LevelUpMotion.SLAM - 0.55F - place * 0.2F;
        return since > 0 ? LevelUpMotion.back(since / 0.38F, 2) : 0;
    }

    // Pushes a pose with the origin at the top left of a card whose middle is at x, y.
    private static void pushCard(GuiGraphics g, float x, float y, float scale, int width) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1);
        g.pose().translate(-width / 2F, -CARD_HEIGHT / 2F, 0);
    }

    private static void card(GuiGraphics g, Font font, Card card, int width, float flash) {
        NoticeArt.box(g, "advancements/title_box", FRAME / 2, 0, width - FRAME / 2, CARD_HEIGHT);
        g.blitSprite(FRAME_SPRITE, 0, 1, FRAME, FRAME);
        if (flash > 0) {
            g.fill(3, 4, FRAME - 3, FRAME - 2, (int) (flash * 190) << 24 | WHITE);
        }
        g.renderItem(new ItemStack(icon(card.kind())), 5, 6);
        int room = width - TEXT_X - 4;
        g.drawString(font, Ui.fit(font, card.title(), room), TEXT_X, 5, 0xFF000000 | WHITE);
        g.drawString(font, Ui.fit(font, card.detail(), room), TEXT_X, 15, 0xFF000000 | GOLD);
    }

    private static Item icon(Kind kind) {
        return switch (kind) {
            case COINS -> Items.GOLD_INGOT;
            case CLAIM -> Items.MAP;
            case FORCE_LOAD -> Items.ENDER_EYE;
            case HOMES -> Items.COMPASS;
            case COSMETIC -> Items.NAME_TAG;
        };
    }

    private static void vertex(VertexConsumer out, Matrix4f pose, float x, float y, float u, float v, int color) {
        out.addVertex(pose, x, y, 0).setColor(color).setUv(u, v).setLight(LightTexture.FULL_BRIGHT);
    }

    private static Burst burst(float delay, float x, float y, float radius, int count, int seed) {
        Random random = new Random(seed);
        float[][] sparks = new float[count][];
        for (int i = 0; i < count; i++) {
            float angle = random.nextFloat() * 6.283F;
            float reach = i % 3 == 0 ? 0.2F + random.nextFloat() * 0.4F : 0.72F + random.nextFloat() * 0.28F;
            sparks[i] = new float[] {angle, radius * reach};
        }
        return new Burst(delay, x, y, seed, sparks);
    }
}
