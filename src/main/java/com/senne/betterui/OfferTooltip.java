package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopFacts.Money;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.FastColor;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.ItemLore;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

/** The tooltip of a shop offer: what the item is, what it costs, who sells it and what a click does. */
final class OfferTooltip {
    static final int WIDTH = 176;
    static final int NARROWEST = 136;
    static final int SMALLEST = 100;
    static final int CURSOR_WIDTH = 8;
    static final int CURSOR_HEIGHT = 12;
    static final int Z = 400;

    private static final int MARGIN = 4;
    private static final int GAP = 3;
    private static final int PAD = 8;
    private static final int TEXT_LEFT = 47;
    private static final int LINE = 10;
    private static final int EFFECT_LINE = 11;
    private static final int ROW = 13;
    private static final int PLATE = 9;
    private static final int BAR = 70;
    private static final int HEAD = 9;
    private static final int MOST_EFFECTS = 8;
    private static final Set<String> EXTRA_ROWS = Set.of("Each", "Variants", "Buys at", "Sold", "Bought");

    private static final int BODY = 0x141A29;
    private static final int ACCENT = 0xB48CFF;
    private static final int SEE_THROUGH = 0xFC000000;
    private static final int BACKING = 0xF005070C;
    private static final int WELL = 0xFF0B0F19;
    private static final int FOOT = 0xF00D121D;
    private static final int LABEL = 0xFF8F9BB5;
    private static final int EFFECT = 0xFFD9C8FF;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int PRICE = 0xFFFFB938;
    private static final int STOCK = 0xFF6DFF7A;
    private static final int SHIFT = 0xFF5CE1FF;
    private static final int HINT = 0xFF9AA6BF;
    private static final int PLATE_LEFT = 0xFF3B475F;
    private static final int PLATE_RIGHT = 0xFF4B5A78;

    private static final Pattern REGISTRY_ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    private static final Pattern TECHNICAL = Pattern.compile("(?i).*(\\bshift\\b|\\bctrl\\b|components?\\b|\\bnbt\\b).*");

    /** The server puts its own lines last in the lore of the icon; the ones before them belong to the item. */
    record Card(int slot, String name, int shopLines, List<Row> rows, String click) {
    }

    record Row(String label, String value, int color, boolean coin, @Nullable String head) {
        private Row(String label, String value, int color) {
            this(label, value, color, false, null);
        }
    }

    /** How much fits: the compact form has no mod plate and effects, the essential one also leaves out rows. */
    record Fit(Rect box, boolean compact, boolean essential, int effects) {
    }

    private record Effect(FormattedCharSequence text, int color, boolean first) {
    }

    private record Hint(String key, String text, int keyColor, int color) {
        int indent(Font font) {
            return PAD + font.width(key + " ") + 4;
        }

        List<FormattedCharSequence> lines(Font font, int width) {
            return font.split(FormattedText.of(text), width - indent(font) - PAD + 1);
        }
    }

    private OfferTooltip() {
    }

    static Card sale(int slot, String name, ShopTerms terms, String shop, String seller, String click) {
        List<Row> rows = new ArrayList<>();
        rows.add(price("Price", terms.bundleSize() == 1 ? terms.price() : terms.bundleSize() + " for " + terms.price(), terms.price()));
        if (!terms.perItem().isEmpty()) {
            rows.add(new Row("Each", terms.perItem(), WHITE));
        }
        String stock = terms.stock();
        String variants = terms.fact("Variants: ");
        if (terms.soldOut()) {
            rows.add(new Row("Stock", stock.equals("0") ? "Sold out" : "Only " + stock + " left, needs " + terms.bundleSize(), UiPalette.RED));
        } else if (!stock.isEmpty()) {
            rows.add(new Row(variants.isEmpty() ? "In stock" : "For sale", stock, STOCK));
        }
        if (!variants.isEmpty()) {
            rows.add(new Row("Variants", variants, WHITE));
        }
        if (!terms.fact("Buys at: ").isEmpty()) {
            rows.add(new Row("Buys at", terms.fact("Buys at: "), STOCK));
        }
        String sold = terms.fact("Sold: ");
        if (!sold.isEmpty() && !sold.equals("0")) {
            rows.add(new Row("Sold", sold, WHITE));
        }
        if (!shop.isEmpty()) {
            rows.add(new Row("Seller", shop, WHITE, false, seller.isEmpty() ? shop : seller));
        }
        return new Card(slot, name, terms.facts().size() + 1, rows, click);
    }

    /** A buy order; the buyer is empty for the player's own one. */
    static Card order(int slot, String name, String pays, long wanted, long got, long have, String buyer, String click) {
        List<Row> rows = new ArrayList<>();
        rows.add(price("Pays", pays + " each", pays));
        rows.add(new Row("Wanted", Long.toString(wanted), WHITE));
        if (!buyer.isEmpty()) {
            rows.add(new Row("You have", Long.toString(have), have > 0 ? STOCK : WHITE));
        }
        if (got > 0) {
            rows.add(new Row("Bought", got + " of " + (got + wanted), WHITE));
        }
        if (!buyer.isEmpty()) {
            rows.add(new Row("Buyer", buyer, WHITE, false, buyer));
        }
        return new Card(slot, name, 4, rows, click);
    }

    private static Row price(String label, String value, String money) {
        String unit = Money.of(money).unit();
        return new Row(label, value, PRICE, List.of("", "coin", "coins").contains(unit), null);
    }

    static String mod(ItemStack stack) {
        String id = stack.getItem().getCreatorModId(stack);
        return ModList.get().getModContainerById(id).map(container -> container.getModInfo().getDisplayName()).orElse(id);
    }

    /** The lines of the normal item tooltip that say something about this item itself. */
    static List<Component> effects(Card card, ItemStack stack, String mod, Font font) {
        ItemStack plain = stack.copy();
        List<Component> lore = plain.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines();
        plain.set(DataComponents.LORE, new ItemLore(lore.subList(0, Math.max(0, lore.size() - card.shopLines()))));
        ItemAttributeModifiers attributes = plain.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
        plain.set(DataComponents.ATTRIBUTE_MODIFIERS, attributes.withTooltip(false));
        Minecraft minecraft = Minecraft.getInstance();
        List<Component> lines = plain.getTooltipLines(Item.TooltipContext.of(minecraft.level), minecraft.player, TooltipFlag.NORMAL);
        return lines.stream().skip(1).filter(line -> says(line, mod, font)).toList();
    }

    private static boolean says(Component line, String mod, Font font) {
        String text = MenuPainter.clean(line.getString()).strip();
        boolean heading = line.getContents() instanceof TranslatableContents words
                && (words.getKey().equals("effect.none") || words.getKey().equals("potion.whenDrank"));
        // Longer than two lines of the card is a description, not an effect.
        return !text.isEmpty() && !heading && !text.equalsIgnoreCase(mod) && !text.startsWith("#")
                && !REGISTRY_ID.matcher(text).matches() && !TECHNICAL.matcher(text).matches()
                && font.width(text) <= 2 * (WIDTH - 2 * PAD);
    }

    /**
     * The fullest form that stands right of, left of, below or above the card, clear of a cursor anywhere on it.
     * Null when the card leaves no room for any; Shift still shows the item then.
     */
    @Nullable
    static Fit fit(Font font, Card card, ItemStack stack, String mod, List<Component> effects, Rect avoid, int pointerX,
                   int screenWidth, int screenHeight) {
        int right = avoid.right() + CURSOR_WIDTH + GAP;
        int below = avoid.bottom() + CURSOR_HEIGHT + GAP;
        int wide = screenWidth - 2 * MARGIN;
        int high = screenHeight - 2 * MARGIN;
        List<Rect> areas = List.of(new Rect(right, MARGIN, screenWidth - MARGIN - right, high),
                new Rect(MARGIN, MARGIN, avoid.x() - GAP - MARGIN, high),
                new Rect(MARGIN, below, wide, screenHeight - MARGIN - below),
                new Rect(MARGIN, MARGIN, wide, avoid.y() - GAP - MARGIN));
        int plate = TEXT_LEFT + Ui.smallWidth(mod.toUpperCase(Locale.ROOT)) + 8 + PAD;
        int most = Math.min(effects.size(), MOST_EFFECTS);
        for (int step = 0; step <= most + 2; step++) {
            boolean compact = step > most;
            boolean essential = step == most + 2;
            int shown = compact ? 0 : most - step;
            for (int side = 0; side < areas.size(); side++) {
                Rect area = areas.get(side);
                int width = Math.min(area.width(), WIDTH);
                width = compact ? width : Math.max(width, plate);
                if (width > area.width() || width < (compact ? SMALLEST : NARROWEST)) {
                    continue;
                }
                int height = compact ? compact(null, font, card, stack, essential, 0, 0, width)
                        : body(null, font, card, stack, mod, effects, shown, 0, 0, width);
                if (height > area.height()) {
                    continue;
                }
                int x = switch (side) {
                    case 0 -> area.x();
                    case 1 -> area.right() - width;
                    default -> Math.clamp(pointerX - width / 2, area.x(), area.right() - width);
                };
                int y = switch (side) {
                    case 2 -> area.y();
                    case 3 -> area.bottom() - height;
                    default -> Math.clamp(avoid.y(), area.y(), area.bottom() - height);
                };
                return new Fit(new Rect(x, y, width, height), compact, essential, shown);
            }
        }
        return null;
    }

    static void draw(GuiGraphics g, Font font, Card card, ItemStack stack, String mod, Rect avoid, int pointerX,
                     int screenWidth, int screenHeight) {
        List<Component> effects = effects(card, stack, mod, font);
        Fit fit = fit(font, card, stack, mod, effects, avoid, pointerX, screenWidth, screenHeight);
        if (fit == null) {
            return;
        }
        Rect box = fit.box();
        g.pose().pushPose();
        g.pose().translate(0, 0, Z);
        frame(g, box);
        if (fit.compact()) {
            compact(g, font, card, stack, fit.essential(), box.x(), box.y(), box.width());
        } else {
            body(g, font, card, stack, mod, effects, fit.effects(), box.x(), box.y(), box.width());
        }
        g.pose().popPose();
    }

    private static void frame(GuiGraphics g, Rect box) {
        int x = box.x();
        int y = box.y();
        ShopArt.panel(g, new Rect(x - 1, y - 1, box.width() + 2, box.height() + 2), 0, BACKING);
        int shade = Math.min(50, box.height());
        g.fillGradient(x, y, box.right(), y + shade, SEE_THROUGH | tint(.72F), SEE_THROUGH | BODY);
        g.fill(x, y + shade, box.right(), box.bottom(), SEE_THROUGH | BODY);
        ShopArt.outline(g, box, 0xFF000000 | tint(.35F));
        int accent = 0xFF000000 | ACCENT;
        for (int corner = 0; corner < 4; corner++) {
            int left = corner % 2 == 0 ? x : box.right() - 5;
            int top = corner < 2 ? y : box.bottom() - 1;
            g.fill(left, top, left + 5, top + 1, accent);
            left = corner % 2 == 0 ? x : box.right() - 1;
            top = corner < 2 ? y : box.bottom() - 5;
            g.fill(left, top, left + 1, top + 5, accent);
        }
    }

    private static int tint(float body) {
        return FastColor.ARGB32.lerp(body, 0xFF000000 | ACCENT, 0xFF000000 | BODY) & 0xFFFFFF;
    }

    /** Draws everything inside the frame, or only measures it without graphics, and returns the height. */
    private static int body(@Nullable GuiGraphics g, Font font, Card card, ItemStack stack, String mod, List<Component> effects,
                            int shown, int x, int y, int width) {
        int rule = y + header(g, font, card, stack, mod, x, y, width);
        rule(g, x, rule, width);
        int line = rule + 9;

        List<Effect> lines = new ArrayList<>();
        for (Component effect : effects.subList(0, shown)) {
            TextColor color = effect.getStyle().getColor();
            boolean curse = color != null && color.getValue() == ChatFormatting.RED.getColor();
            wrapped(font, effect.getString().strip(), width - 13 - PAD, lines, curse ? UiPalette.RED : EFFECT);
        }
        if (shown < effects.size()) {
            wrapped(font, effects.size() - shown + " more, hold Shift", width - 13 - PAD, lines, HINT);
        }
        for (int i = 0; i < lines.size(); i++) {
            Effect effect = lines.get(i);
            line += i == 0 ? 0 : effect.first() ? EFFECT_LINE : LINE;
            if (g != null) {
                if (effect.first()) {
                    g.fill(x + PAD, line, x + PAD + 1, line + 7, 0xFF000000 | ACCENT);
                }
                g.drawString(font, effect.text(), x + 13, line, effect.color());
            }
        }
        if (!lines.isEmpty()) {
            rule(g, x, line + EFFECT_LINE + 6, width);
            line += EFFECT_LINE + 15;
        }

        for (Row row : card.rows()) {
            line += row(g, font, row, x, line, width, ROW);
        }
        int foot = line + 1;
        return foot + footer(g, font, card, x, foot, width, ROW, 6) + 1 - y;
    }

    /** The small form for little room: the item and its name, what it costs and what to press. */
    private static int compact(@Nullable GuiGraphics g, Font font, Card card, ItemStack stack, boolean essential, int x, int y,
                               int width) {
        List<FormattedCharSequence> names = font.split(FormattedText.of(card.name()), width - 2 * PAD - 20);
        int line = y + 4;
        if (g != null) {
            g.renderItem(stack, x + PAD, line);
            for (int i = 0; i < names.size(); i++) {
                g.drawString(font, names.get(i), x + PAD + 20, line + 4 + LINE * i, ink(stack));
            }
        }
        line += Math.max(17, 4 + LINE * names.size());
        if (stack.isDamaged()) {
            if (g != null) {
                wear(g, stack, x + PAD, line + 2);
            }
            line += 8;
        }
        rule(g, x, line + 1, width);
        line += 6;
        for (Row row : card.rows()) {
            if (!essential || !EXTRA_ROWS.contains(row.label())) {
                line += row(g, font, row, x, line, width, LINE);
            }
        }
        return line + footer(g, font, card, x, line, width, LINE, 3) + 1 - y;
    }

    private static int ink(ItemStack stack) {
        TextColor rarity = stack.getRarity().getStyleModifier().apply(Style.EMPTY).getColor();
        return rarity == null ? WHITE : 0xFF000000 | rarity.getValue();
    }

    private static void wrapped(Font font, String text, int width, List<Effect> lines, int color) {
        boolean first = true;
        for (FormattedCharSequence part : font.split(FormattedText.of(text), width)) {
            lines.add(new Effect(part, color, first));
            first = false;
        }
    }

    /** The item, its name, its mod and its wear; returns where the first rule goes. */
    private static int header(@Nullable GuiGraphics g, Font font, Card card, ItemStack stack, String mod, int x, int y, int width) {
        List<FormattedCharSequence> names = font.split(FormattedText.of(card.name()), width - TEXT_LEFT - PAD + 1);
        int below = y + 9 + LINE * names.size() + 2;
        if (g != null) {
            g.fill(x + 7, y + 8, x + 41, y + 42, WELL);
            g.pose().pushPose();
            // Items sit at z 150, so the doubled one is pulled back.
            g.pose().translate(x + 8, y + 9, -150);
            g.pose().scale(2, 2, 2);
            g.renderItem(stack, 0, 0);
            g.pose().popPose();
            int ink = ink(stack);
            for (int i = 0; i < names.size(); i++) {
                g.drawString(font, names.get(i), x + TEXT_LEFT, y + 9 + LINE * i, ink);
            }
            plate(g, mod, x + TEXT_LEFT, below);
            if (stack.isDamaged()) {
                wear(g, stack, x + TEXT_LEFT, below + 15);
            }
        }
        return 50 + LINE * (names.size() - 1);
    }

    private static void plate(GuiGraphics g, String mod, int x, int y) {
        String capitals = mod.toUpperCase(Locale.ROOT);
        int width = Ui.smallWidth(capitals) + 8;
        for (int i = 0; i < width; i++) {
            int color = FastColor.ARGB32.lerp((float) i / (width - 1), PLATE_LEFT, PLATE_RIGHT);
            int cut = i == 0 || i == width - 1 ? 1 : 0;
            g.fill(x + i, y + cut, x + i + 1, y + PLATE - cut, color);
            g.fill(x + i, y + cut, x + i + 1, y + cut + 1, FastColor.ARGB32.lerp(.35F, color, WHITE));
            g.fill(x + i, y + PLATE - cut - 1, x + i + 1, y + PLATE - cut, FastColor.ARGB32.lerp(.35F, color, 0xFF000000));
        }
        Ui.small(g, capitals, x + 4, y + 2, WHITE);
    }

    private static void wear(GuiGraphics g, ItemStack stack, int x, int y) {
        float left = (float) (stack.getMaxDamage() - stack.getDamageValue()) / stack.getMaxDamage();
        int color = 0xFF000000 | stack.getBarColor();
        g.fill(x, y, x + BAR, y + 3, WELL);
        g.fill(x, y, x + Math.max(1, Math.round(BAR * left)), y + 2, color);
        Ui.small(g, Math.max(1, (int) (100 * left)) + "%", x + BAR + 5, y - 2, color);
    }

    private static void rule(@Nullable GuiGraphics g, int x, int y, int width) {
        if (g == null) {
            return;
        }
        int middle = x + width / 2;
        int line = 0xFF000000 | tint(.6F);
        int accent = 0xFF000000 | ACCENT;
        g.fill(x + 7, y, middle - 6, y + 1, line);
        g.fill(middle + 6, y, x + width - 7, y + 1, line);
        g.fill(middle - 1, y - 1, middle + 1, y + 2, accent);
        g.fill(middle - 2, y, middle + 2, y + 1, accent);
    }

    private static int row(@Nullable GuiGraphics g, Font font, Row row, int x, int y, int width, int pitch) {
        String label = row.label().toUpperCase(Locale.ROOT);
        int lead = row.coin() ? Icon.COIN.width() + 3 : row.head() != null ? HEAD + 3 : 0;
        int room = width - 2 * PAD - lead;
        List<FormattedCharSequence> values = font.split(FormattedText.of(row.value()), room);
        int beside = Ui.smallWidth(label) + 6;
        boolean under = values.size() > 1 || font.width(row.value()) > room - beside;
        if (g != null) {
            Ui.small(g, label, x + PAD, y + 1, LABEL);
            int line = under ? y + LINE : y;
            for (FormattedCharSequence value : values) {
                int left = x + width - PAD - font.width(value);
                g.drawString(font, value, left, line, row.color());
                if (value == values.getFirst() && row.coin()) {
                    ShopArt.icon(g, Icon.COIN, left - lead, line, 1, row.color());
                } else if (value == values.getFirst() && row.head() != null) {
                    ShopArt.head(g, font, row.head(), left - lead, line - 1, HEAD);
                }
                line += LINE;
            }
        }
        return pitch + (under ? LINE * values.size() : 0);
    }

    private static int footer(@Nullable GuiGraphics g, Font font, Card card, int x, int y, int width, int pitch, int top) {
        List<Hint> hints = new ArrayList<>();
        if (!card.click().isEmpty()) {
            hints.add(new Hint("Click", card.click(), STOCK, WHITE));
        }
        hints.add(new Hint("Shift", "for item details", SHIFT, HINT));
        int height = top + 2;
        for (Hint hint : hints) {
            height += pitch + LINE * (hint.lines(font, width).size() - 1);
        }
        if (g != null) {
            g.fill(x + 1, y, x + width - 1, y + height, FOOT);
            int line = y + top;
            for (Hint hint : hints) {
                g.drawString(font, hint.key(), x + PAD, line, hint.keyColor());
                for (FormattedCharSequence part : hint.lines(font, width)) {
                    g.drawString(font, part, x + hint.indent(font), line, hint.color());
                    line += LINE;
                }
                line += pitch - LINE;
            }
        }
        return height;
    }
}
