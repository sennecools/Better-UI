package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/** All menu movement. The state outlives screens, because every server menu is a new one; only drawing reads it. */
@EventBusSubscriber(modid = "betterui", value = Dist.CLIENT)
final class Motion {
    // Durations are in milliseconds and distances in GUI pixels.
    static final int WINDOW = 220;
    static final int WINDOW_FADE = 140;
    static final float WINDOW_FROM = 0.94F;
    static final int CARD_DELAY = 120;
    static final int CARD_STEP = 45;
    static final int CARD = 240;
    /** Every card is in place this long after its page opened. */
    static final int SETTLED = 500;
    static final int CARD_RISE = 6;
    static final float HOVER_PER_FRAME = 0.22F;
    static final float LIFT = 2;
    static final int PRESS_HELD = 100;
    static final int PRESS = 180;
    static final int TAB = 220;
    static final int DROP = 500;
    static final int DROP_HEIGHT = 50;
    static final int POP = 300;
    static final int BAR_DELAY = 250;
    static final int BAR_STEP = 50;
    static final int BAR = 800;
    static final int FLASH = 800;
    static final int COUNT = 550;
    static final int COIN_FLIGHT = 500;
    static final int COIN_STEP = 50;
    static final int FLOAT = 1_200;
    static final int BOUGHT = 1_600;
    static final int HOP_DELAY = 350;
    static final int HOP = 500;
    static final float HOP_HEIGHT = 11;
    static final int SHAKE = 300;
    static final int ANSWER = 5_000;
    /** A menu that was not drawn for this long opens anew. */
    static final int IDLE = 300;

    private static final float FRAME = 1000F / 60;
    private static final long LONG_AGO = Long.MIN_VALUE / 2;
    // The font draws a color with less alpha than this as opaque.
    private static final float LEAST_SHOWN = 4 / 255F;
    private static final int STEADY = 100;
    private static final int OVER = 210;
    private static final int FLYING = 350;
    private static final int PAID_WITHIN = 3_000;
    private static final int MENU_IDS = 100;
    private static final TextColor GREEN = TextColor.fromLegacyFormat(ChatFormatting.GREEN);
    private static final TextColor RED = TextColor.fromLegacyFormat(ChatFormatting.RED);
    // The literal answers of the servers; any other red line has nothing to do with the confirmation.
    private static final Set<String> SHOP_REFUSALS = Set.of("That no longer exists.", "That is not yours.",
            "The terms changed. Please check and try again.", "Not enough stock.", "Insufficient funds.", "A limit would be exceeded.",
            "Your shop has no free slot.", "All featured spots are taken.", "The buyback budget is exhausted.",
            "You do not have those items.", "That item holds too much data to be sold. You still have it.", "That is not allowed.",
            "That feature is disabled.", "Another item transfer is still in progress.", "The economy is busy, try again.",
            "The economy is unavailable.", "The operation failed.", "No longer available", "Something went wrong, please try again.",
            "Wait a moment and check both offers first.", "Nothing is offered yet.", "The offers changed. Check them again.",
            "You do not have that many coins.");
    private static final Set<String> WARDROBE_REFUSALS = Set.of("Unknown player", "That no longer exists", "Not eligible right now",
            "Already done", "Limit reached", "Not enough money", "The economy is unavailable", "Already in progress", "Invalid value",
            "Busy, try again", "Better Leveling is unavailable", "Something went wrong");
    private static final Pattern NUMBER = Pattern.compile("\\d[\\d,]*(\\.\\d+)?");

    static LongSupplier clock = Util::getMillis;
    static BooleanSupplier enabled = ChatConfig::menuAnimations;

    /** Closing it undoes the movement. */
    interface Scope extends AutoCloseable {
        Scope NONE = () -> {
        };

        @Override
        void close();
    }

    /** One listing, whatever its price and stock are now. */
    record Offer(String name, List<String> lore, String shop, long bundle) {
        @Nullable
        static Offer of(@Nullable MenuEntry icon) {
            ShopTerms terms = icon == null ? null : ShopTerms.of(icon.lore());
            return terms == null ? null
                    : new Offer(MenuPainter.clean(icon.name()), terms.itemLore(), terms.fact("Shop: "), terms.bundleSize());
        }
    }

    /** What a confirmation is about and which lines of the server answer it. */
    record Question(int menu, @Nullable Offer offer, String cosmetic, boolean buys, Predicate<String> success, Set<String> refusals) {
        // The server names items in its own language, so a purchase is recognized by its amount and total.
        static Question deal(int menu, @Nullable MenuEntry icon) {
            ConfirmView.Deal deal = icon == null ? null : ConfirmView.Deal.of(icon);
            if (deal == null) {
                return new Question(menu, null, "", false, line -> false, SHOP_REFUSALS);
            }
            String start = (deal.buying() ? "Bought " : "Sold ") + deal.count() + "x ";
            String end = deal.buying() ? " for " + deal.total() : "";
            return new Question(menu, Offer.of(icon), "", deal.buying(), line -> line.startsWith(start) && line.endsWith(end), SHOP_REFUSALS);
        }

        static Question cosmetic(int menu, String name) {
            String cosmetic = MenuPainter.clean(name);
            return new Question(menu, null, cosmetic, true, ("Purchased " + cosmetic)::equals, WARDROBE_REFUSALS);
        }

        static Question other(int menu, String title) {
            return new Question(menu, null, "", false,
                    line -> title.equals("Buy a slot?") && line.equals("Bought an extra shop slot"), SHOP_REFUSALS);
        }
    }

    // The place is only for what flies from there.
    private record Choice(Offer offer, String option, double x, double y) {
    }

    private static final class Lit {
        private float value;
        private long at;

        private Lit(long at) {
            this.at = at;
        }
    }

    private record Change(Object value, long at) {
    }

    private record Run(float from, float to, long start, long changed) {
        private float at(long now, int duration) {
            return from + (to - from) * smooth(Math.clamp((now - start) / (float) duration, 0, 1));
        }
    }

    private record Slide(Rect from, Rect to, long start) {
        private Rect at(long now) {
            float u = smooth(Math.clamp((now - start) / (float) TAB, 0, 1));
            return new Rect(Math.round(from.x() + (to.x() - from.x()) * u), to.y(),
                    Math.round(from.width() + (to.width() - from.width()) * u), to.height());
        }
    }

    private static final Map<Object, Lit> LIGHTS = new HashMap<>();
    private static final Map<Object, Run> FILLS = new HashMap<>();
    private static final Map<Object, Change> CHANGES = new HashMap<>();
    private static final Map<Object, Slide> SLIDES = new HashMap<>();
    private static final Map<Object, Boolean> DONE = new HashMap<>();
    private static final Map<Object, Long> FLASHES = new HashMap<>();

    private static boolean seen;
    private static long seenAt;
    private static long windowAt = LONG_AGO;
    private static long contentAt = LONG_AGO;
    @Nullable
    private static Object page;
    @Nullable
    private static Object section;

    private static boolean pressed;
    private static double pressX;
    private static double pressY;
    private static long pressedAt;
    // Where the coins of a confirmation fly from or to.
    private static double fromX;
    private static double fromY;
    private static double priorX;
    private static double priorY;

    // The last amount that was sent, and the one that the last confirmation is about.
    @Nullable
    private static Choice choice;
    @Nullable
    private static Choice confirmed;
    // Open until the server's own success line, because a refusal can be about something else.
    @Nullable
    private static Question question;
    @Nullable
    private static Question succeeded;
    private static long askedAt;
    private static boolean answered;
    private static boolean refused;
    private static long answeredAt;

    private static int shownMenu;
    @Nullable
    private static Offer shown;
    private static Function<String, Rect> places = option -> null;

    private static String balance = "";
    private static double balanceFrom;
    private static double balanceDelta;
    private static long balanceAt;
    private static boolean paidAtPress;
    private static double paidX;
    private static double paidY;
    @Nullable
    private static Rect pill;

    private Motion() {
    }

    static void reset() {
        clear();
        SLIDES.clear();
        DONE.clear();
        FLASHES.clear();
        seen = false;
        windowAt = LONG_AGO;
        contentAt = LONG_AGO;
        page = null;
        section = null;
        pressed = false;
        choice = null;
        confirmed = null;
        question = null;
        succeeded = null;
        answered = false;
        showing(0, null, option -> null);
        balance = "";
        balanceDelta = 0;
        pill = null;
    }

    private static void clear() {
        LIGHTS.clear();
        FILLS.clear();
        CHANGES.clear();
    }

    static boolean on() {
        return enabled.getAsBoolean();
    }

    private static long now() {
        return clock.getAsLong();
    }

    static float out(long age, int delay, int duration) {
        float left = 1 - Math.clamp((age - delay) / (float) duration, 0, 1);
        return 1 - left * left * left;
    }

    static float smooth(float u) {
        float t = Math.clamp(u, 0, 1);
        return t * t * (3 - 2 * t);
    }

    /** Hosts call this first in every frame, also while the menu has nothing to show yet. */
    static void frame() {
        long now = now();
        if (!seen || now - seenAt > IDLE) {
            clear();
            SLIDES.clear();
            page = null;
            section = null;
            windowAt = now;
            contentAt = now;
            seen = true;
        }
        seenAt = now;
    }

    /** Hosts call this once the content is there; the same key, as after a server refresh, changes nothing. */
    static void page(Object key) {
        if (!key.equals(page)) {
            page = key;
            section = null;
            clear();
            contentAt = now();
        }
    }

    static void section(Object key) {
        if (!key.equals(section)) {
            if (section != null) {
                clear();
                contentAt = now();
            }
            section = key;
        }
    }

    /** How opaque the panel of the window is. */
    static float panelShown() {
        return on() ? Math.clamp((now() - windowAt) / (float) WINDOW_FADE, 0, 1) : 1;
    }

    /** How much of what lies on the panel shows; nothing before the panel is opaque, because items cannot be translucent. */
    static float contentShown() {
        return on() ? out(now() - windowAt, WINDOW_FADE, WINDOW - WINDOW_FADE) : 1;
    }

    /** The panel with its bar; {@link #content} is for everything that lies on it. */
    static Scope window(GuiGraphics g, ModalShell shell) {
        float shown = panelShown();
        Scope grown = grown(g, shell);
        if (shown >= 1) {
            return grown;
        }
        Scope hidden = shown < LEAST_SHOWN ? hidden(g) : Scope.NONE;
        g.setColor(1, 1, 1, shown);
        return () -> {
            g.flush();
            g.setColor(1, 1, 1, 1);
            hidden.close();
            grown.close();
        };
    }

    /** What lies on the panel of {@link #window}. It is always drawn, because drawing also makes the hit boxes. */
    static Scope content(GuiGraphics g, ModalShell shell) {
        Scope grown = grown(g, shell);
        float shown = contentShown();
        if (shown >= 1) {
            return grown;
        }
        if (panelShown() < 1) {
            Scope hidden = hidden(g);
            return () -> {
                hidden.close();
                grown.close();
            };
        }
        return () -> {
            cover(g, shell, Math.round(255 * (1 - shown)));
            grown.close();
        };
    }

    // In the colors that the panel has at this height, so nothing but the content seems to change.
    private static void cover(GuiGraphics g, ModalShell shell, int alpha) {
        int bottom = shell.height() - 1;
        int top = mix(UiPalette.PANEL_TOP, UiPalette.PANEL_BOTTOM, ModalShell.NAV_HEIGHT / (float) shell.height());
        int low = mix(UiPalette.PANEL_TOP, UiPalette.PANEL_BOTTOM, bottom / (float) shell.height());
        g.flush();
        g.fillGradient(RenderType.guiOverlay(), shell.x() + 1, shell.y() + ModalShell.NAV_HEIGHT, shell.x() + shell.width() - 1,
                shell.y() + bottom, MenuPainter.alpha(top, alpha), MenuPainter.alpha(low, alpha), OVER);
    }

    // An empty clip also stops items and figures, which ignore a tint.
    private static Scope hidden(GuiGraphics g) {
        g.flush();
        g.enableScissor(0, 0, 0, 0);
        return () -> {
            g.flush();
            g.disableScissor();
        };
    }

    private static Scope grown(GuiGraphics g, ModalShell shell) {
        long age = now() - windowAt;
        if (!on() || age >= WINDOW) {
            return Scope.NONE;
        }
        float u = age / (float) WINDOW - 1;
        float back = 1 + 2.2F * u * u * u + 1.2F * u * u;
        float scale = WINDOW_FROM + (1 - WINDOW_FROM) * back;
        g.pose().pushPose();
        g.pose().translate((shell.x() + shell.width() / 2F) * (1 - scale), (shell.y() + shell.height() / 2F) * (1 - scale), 0);
        g.pose().scale(scale, scale, 1);
        return g.pose()::popPose;
    }

    // Once the window is open, show the first card on the first frame of a new tab or page.
    private static int firstCardDelay() {
        return contentAt - windowAt >= WINDOW ? -CARD_STEP : CARD_DELAY;
    }

    static Scope enter(GuiGraphics g, Rect area, int index) {
        return from(g, area, now() - contentAt, Math.min(firstCardDelay() + index * CARD_STEP, SETTLED - CARD), 0, CARD_RISE, UiPalette.PANEL_TOP);
    }

    /** As {@link #enter}, for a side panel that comes from the left. */
    static Scope slideIn(GuiGraphics g, Rect area) {
        return from(g, area, now() - contentAt, firstCardDelay(), -CARD_RISE, 0, UiPalette.PANEL_TOP);
    }

    /** What fades in from {@code ground} while it slides into place, {@code age} after it appeared. */
    static Scope from(GuiGraphics g, Rect area, long age, int delay, float dx, float dy, int ground) {
        float shown = on() ? out(age, delay, CARD) : 1;
        if (shown >= 1) {
            return Scope.NONE;
        }
        g.pose().pushPose();
        g.pose().translate((1 - shown) * dx, (1 - shown) * dy, 0);
        return () -> {
            // Large items reach far forward, so the cover ignores the depth and everything below it has to be drawn first.
            g.flush();
            g.fill(RenderType.guiOverlay(), area.x(), area.y(), area.right(), area.bottom(), OVER,
                    MenuPainter.alpha(ground, Math.round(255 * (1 - shown))));
            g.pose().popPose();
        };
    }

    static Scope card(GuiGraphics g, Rect box, int index, boolean hovered) {
        if (!on()) {
            return Scope.NONE;
        }
        Scope entering = enter(g, box, index);
        float lift = LIFT * hover(box, hovered);
        int down = sink(g, box);
        if (lift == 0 && down == 0) {
            return entering;
        }
        g.pose().pushPose();
        g.pose().translate(0, down - lift, 0);
        return () -> {
            g.pose().popPose();
            entering.close();
        };
    }

    static float hover(Rect area, boolean hovered) {
        float target = hovered ? 1 : 0;
        if (!on()) {
            return target;
        }
        long now = now();
        Lit lit = LIGHTS.computeIfAbsent(area, key -> new Lit(now));
        lit.value += (target - lit.value) * (float) (1 - Math.pow(1 - HOVER_PER_FRAME, (now - lit.at) / FRAME));
        lit.at = now;
        if (Math.abs(target - lit.value) < 0.01F) {
            lit.value = target;
        }
        return lit.value;
    }

    static int mix(int from, int to, float by) {
        float u = Math.clamp(by, 0, 1);
        int mixed = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            int start = from >>> shift & 0xFF;
            mixed |= Math.round(start + ((to >>> shift & 0xFF) - start) * u) << shift;
        }
        return mixed;
    }

    static Scope lively(GuiGraphics g, float cx, float cy, float hover) {
        if (!on() || hover <= 0) {
            return Scope.NONE;
        }
        float scale = 1 + 0.16F * hover;
        float tilt = (float) Math.sin(now() / 1000.0 * 5) * 5 * hover;
        g.pose().pushPose();
        g.pose().translate(cx, cy - hover, 0);
        g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees(tilt));
        g.pose().scale(scale, scale, 1);
        g.pose().translate(-cx, -cy, 0);
        return g.pose()::popPose;
    }

    static Scope scaled(GuiGraphics g, float cx, float cy, float scale) {
        if (!on() || scale == 1) {
            return Scope.NONE;
        }
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0);
        g.pose().scale(scale, scale, 1);
        g.pose().translate(-cx, -cy, 0);
        return g.pose()::popPose;
    }

    static long since(Object group, Object value) {
        long now = now();
        Change last = CHANGES.get(group);
        if (last == null || !Objects.equals(last.value(), value)) {
            Change next = new Change(value, last == null ? Long.MIN_VALUE : now);
            CHANGES.put(group, next);
            last = next;
        }
        return !on() || last.at() == Long.MIN_VALUE ? Long.MAX_VALUE : now - last.at();
    }

    static float pop(long since) {
        return on() && since < POP ? 1 + 0.12F * (float) Math.sin(since / (double) POP * Math.PI) : 1;
    }

    static float drop(long since) {
        if (!on() || since >= DROP) {
            return 0;
        }
        double u = since / (double) DROP;
        return (float) -(Math.abs(Math.cos(u * Math.PI * 1.5)) * (1 - u) * DROP_HEIGHT);
    }

    static String counted(String text, double from, float u) {
        Matcher number = NUMBER.matcher(text);
        if (u >= 1 || !number.find()) {
            return text;
        }
        double to = Double.parseDouble(number.group().replace(",", ""));
        int decimals = number.group(1) == null ? 0 : number.group(1).length() - 1;
        DecimalFormat format = new DecimalFormat(number.group().contains(",") ? "#,##0" : "0", DecimalFormatSymbols.getInstance(Locale.ROOT));
        format.setMinimumFractionDigits(decimals);
        format.setMaximumFractionDigits(decimals);
        return text.substring(0, number.start()) + format.format(from + (to - from) * u) + text.substring(number.end());
    }

    static float fill(Object key, double fraction) {
        float target = (float) fraction;
        if (!on()) {
            return target;
        }
        long now = now();
        Run run = FILLS.get(key);
        if (run == null) {
            boolean opening = now - contentAt < CARD_DELAY + CARD;
            run = new Run(opening ? 0 : target, target, contentAt + BAR_DELAY + (long) FILLS.size() * BAR_STEP, contentAt);
            FILLS.put(key, run);
        } else if (run.to() != target) {
            // A running timer changes all the time and must not fall behind.
            run = new Run(now - run.changed() < STEADY ? target : run.at(now, BAR), target, now, now);
            FILLS.put(key, run);
        }
        return run.at(now, BAR);
    }

    static float flash(Object key, boolean done) {
        long now = now();
        Boolean before = DONE.put(key, done);
        if (done && Boolean.FALSE.equals(before)) {
            FLASHES.put(key, now);
        }
        Long start = FLASHES.get(key);
        return on() && start != null && now - start < FLASH ? (now - start) / (float) FLASH : -1;
    }

    static void sparks(GuiGraphics g, int cx, int cy, int rx, int ry, float t, int... colors) {
        if (!on() || t < 0 || t >= 1) {
            return;
        }
        float spread = out((long) (t * 1000), 0, 1000);
        for (int i = 0; i < 18; i++) {
            double angle = i * Math.PI * 2 / 18;
            float reach = 0.4F + 0.2F * (i % 4);
            int x = cx + Math.round((float) Math.cos(angle) * rx * reach * spread);
            int y = cy + Math.round((float) Math.sin(angle) * ry * reach * spread + t * t * 13);
            int size = i % 3 == 0 ? 2 : 1;
            g.fill(x, y, x + size, y + size, FLYING, MenuPainter.alpha(colors[i % colors.length], Math.round(255 * (1 - t))));
        }
    }

    static Rect slide(Object group, Rect to) {
        if (!on()) {
            return to;
        }
        long now = now();
        Slide slide = SLIDES.get(group);
        if (slide == null) {
            slide = new Slide(to, to, now);
            SLIDES.put(group, slide);
        } else if (!slide.to().equals(to)) {
            slide = new Slide(slide.at(now), to, now);
            SLIDES.put(group, slide);
        }
        return slide.at(now);
    }

    /** A click or key press at this place of the screen. */
    static void press(double x, double y) {
        priorX = pressX;
        priorY = pressY;
        pressed = true;
        pressX = x;
        pressY = y;
        pressedAt = now();
    }

    private static boolean underPress(GuiGraphics g, Rect area) {
        Vector3f from = g.pose().last().pose().transformPosition(area.x(), area.y(), 0, new Vector3f());
        return pressX >= from.x && pressX < from.x + area.width() && pressY >= from.y && pressY < from.y + area.height();
    }

    /** How far the thing under the press is down. */
    static int sink(GuiGraphics g, Rect area) {
        long age = now() - pressedAt;
        return on() && pressed && age < PRESS && underPress(g, area) ? age < PRESS_HELD ? 2 : 1 : 0;
    }

    /** The sideways offset of the button that was just refused. */
    static float shake(GuiGraphics g, Rect area) {
        long age = now() - answeredAt;
        if (!on() || !answered || !refused || age >= SHAKE || !underPress(g, area)) {
            return 0;
        }
        return (float) Math.sin(age / 25.0) * 3 * (1 - age / (float) SHAKE);
    }

    /** The host sent this amount of a listing; a confirmation of the same listing is about it, also after a new price. */
    static void chose(Offer offer, String option) {
        choice = new Choice(offer, option, pressX, pressY);
    }

    /** The host sent a confirmation; what happens next is the server's answer. */
    static void asked(Question sent) {
        question = sent;
        succeeded = null;
        askedAt = now();
        answered = false;
        confirmed = choice != null && choice.offer().equals(sent.offer()) ? choice : null;
        fromX = confirmed == null ? priorX : confirmed.x();
        fromY = confirmed == null ? priorY : confirmed.y();
    }

    /** Hosts call this in every frame with the listing they draw, or null, and where each amount of it is. */
    static void showing(int menu, @Nullable Offer offer, Function<String, Rect> options) {
        shownMenu = menu;
        shown = offer;
        places = options;
    }

    private static boolean bought() {
        return answered && !refused && succeeded != null && succeeded.buys() && now() - answeredAt < BOUGHT;
    }

    // The server numbers its menus in a row and goes from the confirmation straight back to the listing.
    private static boolean boughtShown() {
        return bought() && succeeded.offer() != null && succeeded.offer().equals(shown) && shownMenu == succeeded.menu() % MENU_IDS + 1;
    }

    /** Whether the server just confirmed the purchase of the amount on this card. */
    static boolean bought(Rect card) {
        return boughtShown() && confirmed != null && card.equals(places.apply(confirmed.option()));
    }

    /** Whether the server just confirmed the purchase of this cosmetic. */
    static boolean purchased(String cosmeticName) {
        return bought() && !succeeded.cosmetic().isEmpty() && succeeded.cosmetic().equals(MenuPainter.clean(cosmeticName));
    }

    /** The big picture of what was just bought hops once and throws sparks. */
    static Scope hop(GuiGraphics g, Rect area) {
        if (!on() || !boughtShown()) {
            return Scope.NONE;
        }
        long age = now() - answeredAt;
        float up = (float) Math.sin(Math.clamp((age - HOP_DELAY) / (float) HOP, 0, 1) * Math.PI);
        float cx = area.x() + area.width() / 2F;
        float cy = area.y() + area.height() / 2F;
        g.pose().pushPose();
        g.pose().translate(cx, cy - up * HOP_HEIGHT, 0);
        g.pose().scale(1 + 0.12F * up, 1 + 0.12F * up, 1);
        g.pose().translate(-cx, -cy, 0);
        return () -> {
            g.pose().popPose();
            sparks(g, Math.round(cx), Math.round(cy), area.width(), area.height(), age / (float) FLASH, 0xFFFFD75A, 0xFFFFF3B8, UiPalette.GREEN);
        };
    }

    /** Takes the server's answer to the open confirmation and leaves every other line alone. */
    static boolean answer(Component message) {
        if (question == null || now() - askedAt > ANSWER) {
            return false;
        }
        TextColor color = message.getStyle().getColor();
        String line = MenuPainter.clean(message.getString());
        boolean yes = GREEN.equals(color) && question.success().test(line);
        boolean no = RED.equals(color) && question.refusals().contains(line);
        if (!yes && !no) {
            return false;
        }
        answered = true;
        refused = no;
        answeredAt = now();
        if (yes) {
            succeeded = question;
            question = null;
        }
        return true;
    }

    // Before other mods can hide or rewrite the line.
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void onSystemMessage(ClientChatReceivedEvent.System event) {
        if (!event.isOverlay() && answer(event.getMessage())) {
            ClientUi.requestHeader();
        }
    }

    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        reset();
    }

    private static double number(String text) {
        Matcher number = NUMBER.matcher(text);
        return number.find() ? Double.parseDouble(number.group().replace(",", "")) : Double.NaN;
    }

    /** Takes the balance the server sent and answers the text to show while it counts there. */
    static String balance(String sent) {
        long now = now();
        if (!sent.equals(balance)) {
            double before = number(balance);
            double after = number(sent);
            if (!Double.isNaN(before) && !Double.isNaN(after) && before != after) {
                balanceFrom = before;
                balanceDelta = after - before;
                balanceAt = now;
                boolean settled = answered && !refused && now - answeredAt < PAID_WITHIN;
                paidAtPress = settled || pressed && now - pressedAt < PAID_WITHIN;
                paidX = settled ? fromX : pressX;
                paidY = settled ? fromY : pressY;
            }
            balance = sent;
        }
        if (!on() || balanceDelta == 0) {
            return sent;
        }
        return counted(sent, balanceFrom, out(now - balanceAt, flight(), COUNT));
    }

    // Money that flies in is counted when it arrives.
    private static int flight() {
        return paidAtPress && balanceDelta > 0 ? COIN_FLIGHT : 0;
    }

    /** 0 to 1 and back while the balance jumps. */
    static float bump() {
        long age = now() - balanceAt - flight();
        if (!on() || balanceDelta == 0 || age < 0 || age >= 750) {
            return 0;
        }
        return (float) Math.abs(Math.sin(age / 1000.0 * 14)) * (1 - age / 750F);
    }

    static int bumpColor(int color) {
        return mix(color, balanceDelta > 0 ? UiPalette.TEXT : UiPalette.RED, bump() * 0.8F);
    }

    /** Where the shell drew the balance in this frame, or null while it hides it. */
    static void pill(@Nullable Rect area) {
        pill = area;
    }

    /** The coins in the air and the amount that floats away; hosts draw it above the page and below tooltips. */
    static void overlay(GuiGraphics g, Font font) {
        long age = now() - balanceAt;
        if (!on() || pill == null || balanceDelta == 0 || age >= COIN_FLIGHT + FLOAT) {
            return;
        }
        boolean gain = balanceDelta > 0;
        if (paidAtPress) {
            coins(g, age, gain);
        }
        float v = (age - flight()) / (float) FLOAT;
        if (v >= 0 && v < 1) {
            String text = (gain ? "+" : "-") + HubData.amount(Math.abs(balanceDelta));
            int alpha = Math.max(4, Math.round(255 * (1 - v * v * v)));
            g.pose().pushPose();
            g.pose().translate(pill.x() + (pill.width() - font.width(text)) / 2F, pill.bottom() + 2 + v * 5, FLYING);
            g.drawString(font, text, 0, 0, MenuPainter.alpha(gain ? UiPalette.GREEN : UiPalette.RED, alpha), true);
            g.pose().popPose();
        }
    }

    private static void coins(GuiGraphics g, long age, boolean gain) {
        double homeX = pill.x() + pill.width() / 2.0;
        double homeY = pill.y() + pill.height() / 2.0;
        int count = gain ? 9 : 5;
        for (int i = 0; i < count; i++) {
            float u = (age - i * COIN_STEP) / (float) COIN_FLIGHT;
            if (u <= 0 || u >= 1) {
                continue;
            }
            float v = smooth(u);
            double fromX = gain ? paidX : homeX;
            double fromY = gain ? paidY : homeY;
            double toX = gain ? homeX : paidX;
            double toY = gain ? homeY : paidY;
            double arc = Math.sin(v * Math.PI) * (gain ? 15 : -20);
            g.pose().pushPose();
            g.pose().translate(fromX + (toX - fromX) * v - 5, fromY + (toY - fromY) * v + arc - 5, FLYING);
            ShopArt.icon(g, ShopArt.Icon.COIN, 0, 0, 1, UiPalette.GOLD);
            g.pose().popPose();
        }
    }
}
