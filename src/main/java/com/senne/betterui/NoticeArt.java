package com.senne.betterui;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.ToIntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.GuiSpriteManager;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.client.resources.metadata.gui.GuiSpriteScaling;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/** The shell of a notice as on the game's advancements screen: framed picture, title bar and the box that folds out. */
final class NoticeArt {
    static final int WIDTH = 190;
    private static final int FRAME = 26;
    private static final int BAR_X = 6;
    private static final int BAR_Y = 3;
    private static final int BAR_WIDTH = WIDTH - BAR_X;
    private static final int BAR_HEIGHT = 20;
    private static final int TITLE_X = 32;
    private static final int TITLE_Y = 9;
    private static final int TEXT_RIGHT = WIDTH - 9;
    static final int HEADER_ROOM = TEXT_RIGHT - TITLE_X;
    private static final int HEADER_GAP = 5;
    // The advancements screen's own size of the two bar sprites, which carry no slice metadata.
    private static final int SOURCE_WIDTH = 200;
    private static final int SOURCE_HEIGHT = 26;
    private static final int BORDER = 5;
    private static final String DAILY_PICTURE = "{count:1,id:\"minecraft:gold_ingot\"}";
    private static final Pattern NUMBER = Pattern.compile("\\d[\\d,]*(\\.\\d+)?");
    private static final Pattern UNIT = Pattern.compile("(.*\\d)\\s+[\\p{L} ]+");

    private NoticeArt() {
    }

    static int height(NoticeQueue.Card c) {
        return NoticeBody.height(c);
    }

    /** Draws the notice with its frame at {@code x, y}, {@code q} seconds after it came; returns its full height. */
    static int render(GuiGraphics g, NoticeQueue.Card c, int x, int y, double q, long elapsed) {
        int height = height(c);
        double fold = fold(q);
        if (fold > 0) {
            box(g, "advancements/title_box", x + BAR_X, y + 2, BAR_WIDTH, foldHeight(height, fold));
        }
        int bar = barWidth(q);
        box(g, c.invitation() ? "advancements/box_unobtained" : "advancements/box_obtained", x + BAR_X, y + BAR_Y, bar,
                BAR_HEIGHT);
        g.blitSprite(ResourceLocation.withDefaultNamespace(frame(c.kind())), x, y, FRAME, FRAME);
        picture(g, c, x + FRAME / 2, y + FRAME / 2, pop(q, 0.05));
        header(g, c, x, y, q, bar);
        if (open(q)) {
            NoticeBody.draw(g, c, x, y, q, elapsed);
        }
        return height;
    }

    /** A stack with its centre at {@code cx, cy}, 16 pixels wide at scale 1. */
    static void item(GuiGraphics g, String snbt, int cx, int cy, float scale) {
        if (scale <= 0.02F) {
            return;
        }
        push(g, cx, cy, scale);
        g.renderItem(ChatIcons.stack(snbt), -8, -8);
        g.pose().popPose();
    }

    /** A player's face with its centre at {@code cx, cy}, 16 pixels wide at scale 1. */
    static void head(GuiGraphics g, UUID id, int cx, int cy, float scale) {
        if (scale <= 0.02F) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        PlayerInfo player = minecraft.getConnection() == null ? null : minecraft.getConnection().getPlayerInfo(id);
        PlayerSkin skin = player != null ? player.getSkin() : DefaultPlayerSkin.get(id);
        push(g, cx, cy, scale);
        PlayerFaceRenderer.draw(g, skin, -8, -8, 16);
        g.pose().popPose();
    }

    /** A vanilla sprite at any size with its corners kept; a resource pack's own slicing wins. */
    static void box(GuiGraphics g, String sprite, int x, int y, int w, int h) {
        ResourceLocation id = ResourceLocation.withDefaultNamespace(sprite);
        GuiSpriteManager sprites = Minecraft.getInstance().getGuiSprites();
        if (!(sprites.getSpriteScaling(sprites.getSprite(id)) instanceof GuiSpriteScaling.Stretch)) {
            g.blitSprite(id, x, y, w, h);
            return;
        }
        for (Slice column : slices(SOURCE_WIDTH, w)) {
            for (Slice row : slices(SOURCE_HEIGHT, h)) {
                if (column.size() <= 0 || row.size() <= 0) {
                    continue;
                }
                g.pose().pushPose();
                g.pose().translate(x + column.at(), y + row.at(), 0);
                g.pose().scale(column.size() / (float) column.length(), row.size() / (float) row.length(), 1);
                g.blitSprite(id, SOURCE_WIDTH, SOURCE_HEIGHT, column.from(), row.from(), 0, 0, column.length(),
                        row.length());
                g.pose().popPose();
            }
        }
    }

    /** One of three strips: {@code length} source pixels from {@code from} drawn {@code size} wide at {@code at}. */
    record Slice(int from, int length, int at, int size) {
    }

    static List<Slice> slices(int source, int size) {
        int edge = Math.min(BORDER, size / 2);
        return List.of(new Slice(0, edge, 0, edge),
                new Slice(BORDER, source - 2 * BORDER, edge, size - 2 * edge),
                new Slice(source - edge, edge, size - edge, edge));
    }

    static double outc(double t) {
        double left = 1 - Math.clamp(t, 0, 1);
        return 1 - left * left * left;
    }

    /** The scale of a picture that pops in from {@code start} seconds on, a little past 1 before it settles. */
    static float pop(double q, double start) {
        if (q <= start) {
            return 0;
        }
        double t = Math.clamp((q - start) / 0.35, 0, 1) - 1;
        return (float) (1 + t * t * (3 * t + 2));
    }

    static int barWidth(double q) {
        return FRAME + (int) Math.round((WIDTH - 32) * outc((q - 0.2) / 0.35));
    }

    static double fold(double q) {
        return outc((q - 0.45) / 0.35);
    }

    static int foldHeight(int height, double fold) {
        return Math.max(24, 22 + (int) Math.round((height - 25) * fold));
    }

    static boolean open(double q) {
        return fold(q) > 0.95;
    }

    static String frame(NoticeKind kind) {
        return "advancements/" + switch (kind) {
            case TRADE_REQUEST, COINFLIP_INVITE, GAMES_INVITE -> "goal_frame_unobtained";
            case DAILY_REWARD_REMINDER -> "challenge_frame_obtained";
            default -> "task_frame_obtained";
        };
    }

    private static void picture(GuiGraphics g, NoticeQueue.Card c, int cx, int cy, float scale) {
        if (c.invitation() && c.head() != null) {
            head(g, c.head(), cx, cy, scale);
        } else {
            boolean daily = c.kind() == NoticeKind.DAILY_REWARD_REMINDER && c.item() == null;
            item(g, daily ? DAILY_PICTURE : c.picture(), cx, cy, scale);
        }
    }

    private static void header(GuiGraphics g, NoticeQueue.Card c, int x, int y, double q, int bar) {
        Font font = Minecraft.getInstance().font;
        String amount = amount(c);
        Header header = fit(titles(c), amount, HEADER_ROOM, font::width);
        if (bar > WIDTH - 40) {
            g.drawString(font, header.title(), x + TITLE_X, y + TITLE_Y, 0xFFFFFFFF);
        }
        if (header.amount() != null && bar >= WIDTH - 7) {
            String shown = gain(c.kind()) ? counted(header.amount(), outc((q - 0.4) / 0.7)) : header.amount();
            g.drawString(font, shown, x + TEXT_RIGHT - font.width(shown), y + TITLE_Y, 0xFFFFFFFF);
        }
    }

    private static boolean gain(NoticeKind kind) {
        return kind == NoticeKind.SHOP_SALES || kind == NoticeKind.DAILY_REWARD_REMINDER;
    }

    /** What stands on the right of the bar, or null: coins that come in, or what an invitation is played for. */
    @Nullable
    static String amount(NoticeQueue.Card c) {
        if (c.invitation() && c.details().stake() != null) {
            return c.details().stake();
        }
        String money = c.money();
        if (money == null || !gain(c.kind()) || money.startsWith("+") || money.startsWith("-")) {
            return money;
        }
        return "+" + money;
    }

    /** The titles of this notice, longest first. */
    static List<String> titles(NoticeQueue.Card c) {
        return switch (c.kind()) {
            case SHOP_SALES -> List.of("Sold!");
            case DAILY_REWARD_REMINDER -> c.money() != null && c.money().contains("coin")
                    ? List.of("Daily coins", "Daily") : List.of("Daily reward", "Daily");
            case SHOP_ORDERS -> List.of(c.title(), "Order filled");
            case INBOX_ITEMS -> List.of(c.title(), "Inbox");
            case TRADE_REQUEST -> List.of(c.title(), "Trade");
            case COINFLIP_INVITE -> List.of(c.title(), "Coinflip");
            case GAMES_INVITE -> List.of(c.title(), "Game");
            default -> List.of(c.title());
        };
    }

    record Header(String title, @Nullable String amount) {
    }

    /** A title and an amount that share the bar: the title gets shorter before the amount does, a number is never cut. */
    static Header fit(List<String> titles, @Nullable String amount, int room, ToIntFunction<String> width) {
        if (amount != null) {
            Matcher unit = UNIT.matcher(amount);
            List<String> amounts = unit.matches() ? List.of(amount, unit.group(1)) : List.of(amount);
            for (String form : amounts) {
                for (String title : titles) {
                    if (width.applyAsInt(title) + HEADER_GAP + width.applyAsInt(form) <= room) {
                        return new Header(title, form);
                    }
                }
            }
            for (String form : amounts) {
                if (width.applyAsInt(form) <= room) {
                    return new Header("", form);
                }
            }
        }
        for (String title : titles) {
            if (width.applyAsInt(title) <= room) {
                return new Header(title, null);
            }
        }
        return new Header("", null);
    }

    /** The amount as it stands while it counts up: its first number at {@code progress} of the way, the rest as is. */
    static String counted(String amount, double progress) {
        Matcher number = NUMBER.matcher(amount);
        if (progress >= 1 || !number.find()) {
            return amount;
        }
        String found = number.group();
        BigDecimal target = new BigDecimal(found.replace(",", ""));
        BigDecimal now = target.multiply(BigDecimal.valueOf(Math.max(0, progress)))
                .setScale(target.scale(), RoundingMode.DOWN);
        String shown = found.indexOf(',') < 0 ? now.toPlainString()
                : String.format(Locale.US, "%,." + target.scale() + "f", now);
        return amount.substring(0, number.start()) + shown + amount.substring(number.end());
    }

    private static void push(GuiGraphics g, int cx, int cy, float scale) {
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0);
        g.pose().scale(scale, scale, scale);
    }
}
