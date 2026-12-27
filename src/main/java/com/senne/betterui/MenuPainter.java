package com.senne.betterui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Style;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

final class MenuPainter {
    static final int RAISED = UiPalette.RAISED;
    static final int BORDER = UiPalette.BORDER;
    static final int TEXT = UiPalette.TEXT;
    static final int DISABLED = UiPalette.DISABLED;

    private static final int LINE = 10;
    private static final int GLYPH = 8;
    private static final int ICON = 16;
    private static final int ICON_BOX = 20;
    private static final int FOOTER = 13;
    private static final int FULL_HEIGHT = ICON_BOX + FOOTER + 7;
    private static final int GAUGE = 14;
    private static final int DAY_STRIP = 11;
    private static final int XP_SEGMENTS = 10;
    private static final int MAX_PIPS = 20;
    private static final String ELLIPSIS = "...";
    private static final int NARROW = 40;
    private static final int BADGE = 10;
    private static final int LOCK = 7;
    private static final int CHALLENGE_HEIGHT = 28;
    private static final Pattern DAY = Pattern.compile("Day \\d+");
    private static final Pattern REWARD_PART = Pattern.compile("(?<= \\+ )");
    private static final Pattern PRODUCT = Pattern.compile(
            "(?:Price|Pays): .+ each|(?:Stock|Sold|Shop|Owner|Buyer|Buying|Selling): .+|Click another inventory item to change");
    private static final Pattern TRADED = Pattern.compile("(?:Buying|Selling): (\\d+)\\b.*");
    private static final Pattern REST = Pattern.compile("((Sold out): \\d+ left), .+");
    private static final Pattern OFFER = Pattern.compile("(.+?)(?: for (\\d+) items(?:, .+)?| each)");
    private static final Pattern UNIT = Pattern.compile(" \\D+$");
    private static final Pattern PER_PURCHASE = Pattern.compile("Per purchase: (\\d+) items?");
    private static final Pattern STOCK = Pattern.compile("Stock: (\\d+)");

    private MenuPainter() {
    }

    static void draw(GuiGraphics g, Font font, MenuKind kind, MenuEntry entry, MenuLayout.Cell cell, ItemStack stack, boolean hovered) {
        draw(g, font, kind, entry, cell, stack, hovered, List.of());
    }

    /** Also leaves room for what {@link MenuExtras} adds to the card from the other entries. */
    static void draw(GuiGraphics g, Font font, MenuKind kind, MenuEntry entry, MenuLayout.Cell cell, ItemStack stack, boolean hovered,
            List<MenuEntry> entries) {
        if (entry.role() == MenuKind.Role.HIDDEN || kind == MenuKind.LEVELING && isTodayHeader(entry)) {
            return;
        }
        String cleaned = clean(entry.name());
        String name = cleaned.isEmpty() ? clean(stack.getHoverName().getString()) : cleaned;
        // A barrier is what the limits menu shows for a group without a block of its own.
        boolean icon = showIcon(kind, entry) && !(kind == MenuKind.LIMITS && stack.is(Items.BARRIER));
        new Painter(g, font, kind, name, Details.parse(entry.lore()), cell, stack, icon,
                !hidesCount(kind, entry, stack.getCount()), hovered,
                MenuExtras.reserved(kind, entries, cell)).draw(entry.role());
    }

    /** Draws the summary of the Today menu, which {@link #draw} leaves out. */
    static void drawTodayHeader(GuiGraphics g, Font font, List<MenuEntry> entries, List<MenuLayout.Cell> cells) {
        for (MenuEntry entry : entries) {
            if (!isTodayHeader(entry)) {
                continue;
            }
            for (MenuLayout.Cell cell : cells) {
                if (cell.slot() == entry.slot()) {
                    new Painter(g, font, MenuKind.LEVELING, clean(entry.name()), Details.parse(entry.lore()), cell,
                            ItemStack.EMPTY, false, true, false, 0).summary(entry.slot());
                }
            }
        }
    }

    /** Whether the item is a picture of what the entry offers, rather than a stand-in for a button. */
    static boolean showIcon(MenuKind kind, MenuEntry entry) {
        String name = clean(entry.name());
        if (entry.role() != MenuKind.Role.CARD || name.startsWith("Unknown item: ")) {
            return false;
        }
        Stream<String> lore = entry.lore().lines().map(MenuPainter::clean);
        return switch (kind) {
            case SHOP -> lore.anyMatch(line -> PRODUCT.matcher(line).matches());
            case ECONOMY -> lore.anyMatch(line -> line.startsWith("Received: ") || line.startsWith("Stake: ")
                    || line.equals("Heads") || line.equals("Tails"));
            case RTP -> lore.anyMatch(line -> line.startsWith("Biome from ") || line.startsWith("Structure from "));
            case LIMITS -> lore.anyMatch(line -> line.startsWith("You: ") || line.equals("[Highlight]"));
            case LEVELING, DAILY -> false;
            case GENERIC -> !MenuLabels.isNavigation(name);
        };
    }

    /** Whether the item count is not the amount a player gets: the stock of an older server, or not the amount to confirm. */
    static boolean hidesCount(MenuKind kind, MenuEntry entry, int count) {
        if (kind != MenuKind.SHOP || entry.role() != MenuKind.Role.CARD) {
            return false;
        }
        ShopTerms terms = ShopTerms.of(entry.lore());
        List<String> facts = terms != null ? terms.facts() : entry.lore().lines().map(MenuPainter::clean).toList();
        // The item's own lore comes first and can contain the same line.
        Matcher traded = facts.reversed().stream().map(TRADED::matcher).filter(Matcher::matches).findFirst().orElse(null);
        if (traded != null) {
            return !traded.group(1).equals(Integer.toString(count));
        }
        return facts.stream().anyMatch(line -> line.startsWith("Stock: "))
                && facts.stream().noneMatch(line -> line.startsWith("Per purchase: "));
    }

    /** The texts for a status, from most to least complete. */
    static List<String> statusLabels(String status) {
        Matcher rest = REST.matcher(status);
        if (rest.matches()) {
            return List.of(status, rest.group(1), rest.group(2));
        }
        return status.equals("Out of stock") ? List.of(status, "Sold out") : List.of(status);
    }

    /** Shorter texts for a line on a shop card, from most to least complete, each with whole numbers. */
    static List<String> shorter(String line) {
        Matcher amount = PER_PURCHASE.matcher(line);
        if (amount.matches()) {
            return List.of("Per purchase: " + amount.group(1), amount.group(1) + " per sale");
        }
        Matcher stock = STOCK.matcher(line);
        if (stock.matches()) {
            return List.of(stock.group(1) + " left");
        }
        if (line.equals("Stock: Unlimited")) {
            return List.of("Unlimited", "No limit");
        }
        Matcher offer = OFFER.matcher(line);
        if (!offer.matches()) {
            return List.of();
        }
        String price = offer.group(1);
        String number = UNIT.matcher(price).replaceFirst("");
        String count = offer.group(2);
        return count == null ? List.of(price, number) : List.of(price + " for " + count + " items", price + " for " + count,
                price + " / " + count + "x", number + " / " + count + "x", price, number);
    }

    static List<String> toggleLabels(String label) {
        return label.endsWith(" only") ? List.of(label, label.substring(0, label.length() - " only".length())) : List.of(label);
    }

    // Other leveling menus use these slots too, but never with these names.
    static boolean isTodayHeader(MenuEntry entry) {
        String name = clean(entry.name());
        return switch (entry.slot()) {
            case 10 -> name.equals("Daily claim");
            case 12 -> name.equals("Remaining daily XP");
            case 14 -> name.equals("Remaining XP");
            case 16 -> name.equals("Daily challenges");
            default -> false;
        };
    }

    static String clean(String value) {
        return ChatFormatting.stripFormatting(value).strip();
    }

    static int gaugeColor(MenuKind kind, double fraction) {
        return fraction < 1 ? UiPalette.CYAN : kind == MenuKind.LIMITS ? UiPalette.RED : UiPalette.GREEN;
    }

    static List<Part> priceParts(String price) {
        return Stream.of(REWARD_PART.split(price))
                .map(part -> new Part(part, part.equals("Free") || part.contains(" XP") ? UiPalette.TEXT : UiPalette.GOLD)).toList();
    }

    static int alpha(int color, int alpha) {
        return color & 0xFFFFFF | alpha << 24;
    }

    enum Tone {
        GOOD(UiPalette.GREEN), BAD(UiPalette.RED), ACTIVE(UiPalette.CYAN), PRICE(UiPalette.GOLD), PLAIN(UiPalette.TEXT),
        IDLE(UiPalette.MUTED);

        final int color;

        Tone(int color) {
            this.color = color;
        }
    }

    record Status(String text, Tone tone) {
    }

    record Part(String text, int color) {
    }

    private record Line(List<Part> parts) {
        Line(String text, int color) {
            this(List.of(new Part(text, color)));
        }

        String text() {
            return parts.stream().map(Part::text).collect(Collectors.joining());
        }

        Line and(String detail) {
            return new Line(Stream.concat(parts.stream(), Stream.of(new Part(" · " + detail, UiPalette.MUTED))).toList());
        }
    }

    record Badge(String text, Tone tone, boolean locked, String trailing) {
        private static final String MILESTONE = "Unlocked by reaching level ";
        private static final String REQUIREMENT = "Requires level ";

        @Nullable
        static Badge of(Details details) {
            if (!details.gauges().isEmpty()) {
                return null;
            }
            String status = details.status() == null ? "" : details.status().text();
            if (status.equals("Equipped") || status.equals("Owned")) {
                return new Badge(status, details.status().tone(), false, details.action());
            }
            if (status.startsWith(REQUIREMENT)) {
                return new Badge("Level " + status.substring(REQUIREMENT.length()), Tone.BAD, true, details.price());
            }
            if (status.equals("Not for sale") || status.equals("The economy is unavailable")) {
                return new Badge(status.equals("Not for sale") ? status : "Unavailable", Tone.BAD, true, details.price());
            }
            if (!details.price().isEmpty() && !details.action().isEmpty()) {
                return new Badge(details.price(), details.price().equals("Free") ? Tone.PLAIN : Tone.PRICE, false,
                        details.action().equals("Click again to confirm") ? "Confirm" : details.action());
            }
            String level = details.value(MILESTONE);
            return level.isEmpty() ? null : new Badge("Level " + level, Tone.PLAIN, true, "");
        }
    }

    record ChallengeHeader(String title, List<String> rerolls) {
        private static final Pattern LEFT = Pattern.compile("(\\d+) / \\d+");

        static ChallengeHeader of(Details details) {
            if (details.gauges().isEmpty()) {
                return new ChallengeHeader("Daily Challenges", details.notes());
            }
            String free = left(details.value("Free rerolls left: "));
            String paid = left(details.value("Paid rerolls left: "));
            String counts = free + " Free · " + paid + " Paid";
            return new ChallengeHeader("Daily Challenges (" + details.gauges().getFirst().value() + ")",
                    List.of("Rerolls: " + counts, counts));
        }

        private static String left(String ratio) {
            Matcher matcher = LEFT.matcher(ratio);
            return matcher.matches() ? matcher.group(1) : "0";
        }
    }

    record Gauge(String label, String value, long amount, long max) {
        double fraction() {
            return max <= 0 ? 1 : Mth.clamp((double) amount / max, 0, 1);
        }

        String percent() {
            return (int) (fraction() * 100) + "%";
        }
    }

    /** The lore of one menu entry, sorted into the parts a card can show. */
    record Details(String price, String action, String cooldown, String unavailable, Status status, List<Gauge> gauges,
            List<String> notes) {
        private static final Pattern FACT = Pattern.compile("([^:]+): (.+)");
        private static final String AMOUNT = "(\\d{1,3}(?:,\\d{3}){1,5}|\\d{1,18})";
        private static final Pattern RATIO = Pattern.compile("(?:([^:]+): )?" + AMOUNT + " ?/ ?" + AMOUNT + "(?![\\d, ]*/)( .+)?");
        private static final Pattern WANTED = Pattern.compile("(\\d{1,18}) of (\\d{1,18})");
        private static final Pattern TEXT_BAR = Pattern.compile("[|.]+ (\\d{1,3})%");
        private static final Pattern EACH = Pattern.compile(".*\\d.* each");
        private static final Pattern CLICK = Pattern.compile("(?i)(?:left )?click\\b.*|left: .+|\\[.+]");
        private static final Pattern STATUS_CLICK = Pattern.compile("(?i)(.+) - (click .+)");
        private static final Pattern CLICK_TO = Pattern.compile("(?i)(?:(?:left )?click to|left:) ");
        private static final Pattern POSITION = Pattern.compile("-?\\d+ / -?\\d+ / -?\\d+");
        private static final Pattern DIMENSION = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
        private static final Pattern ADJUSTMENT = Pattern.compile(" \\(.*\\)$");

        static Details parse(String lore) {
            String price = "";
            String priceLabel = "";
            String action = "";
            String cooldown = "";
            String unavailable = "";
            String dimension = "";
            Status status = null;
            long percent = -1;
            List<Gauge> gauges = new ArrayList<>();
            List<String> notes = new ArrayList<>();
            for (String raw : lore.split("\\R")) {
                String line = clean(raw);
                Matcher statusClick = STATUS_CLICK.matcher(line);
                if (statusClick.matches()) {
                    line = statusClick.group(1);
                    action = verb(statusClick.group(2));
                }
                if (line.isEmpty()) {
                    continue;
                }
                Matcher textBar = TEXT_BAR.matcher(line);
                if (textBar.matches()) {
                    percent = Long.parseLong(textBar.group(1));
                    continue;
                }
                Gauge gauge = gauge(line);
                if (gauge != null) {
                    gauges.add(gauge);
                    continue;
                }
                if (CLICK.matcher(line).matches()) {
                    if (action.isEmpty()) {
                        action = verb(line);
                    } else {
                        notes.add(line);
                    }
                    continue;
                }
                Matcher fact = FACT.matcher(line);
                String label = fact.matches() ? fact.group(1).toLowerCase(Locale.ROOT) : "";
                String value = label.isEmpty() ? line : fact.group(2);
                if (isPrice(label) || label.isEmpty() && EACH.matcher(line).matches()) {
                    if (price.isEmpty()) {
                        price = value.equals("free") || value.startsWith("free (") ? "Free" : value;
                        priceLabel = label;
                        continue;
                    }
                    if (label.equals("reward") && priceLabel.equals(label)) {
                        price += " + " + value;
                        continue;
                    }
                }
                if (label.equals("cooldown")) {
                    cooldown = value.equals("none") ? "No cooldown" : "Every " + ADJUSTMENT.matcher(value).replaceFirst("");
                    continue;
                }
                if (label.equals("unavailable") && unavailable.isEmpty()) {
                    unavailable = capitalized(value);
                    continue;
                }
                Status found = label.equals("stock") && value.equals("0") ? new Status("Out of stock", Tone.BAD) : status(line);
                if (found != null && (status == null || found.tone() == Tone.BAD && status.tone() != Tone.BAD)) {
                    if (status != null) {
                        notes.add(status.text());
                    }
                    status = found;
                } else if (DIMENSION.matcher(line).matches()) {
                    dimension = line;
                } else if (label.equals("stock") || POSITION.matcher(line).matches()) {
                    notes.addFirst(line);
                } else {
                    notes.add(line);
                }
            }
            if (!dimension.isEmpty()) {
                notes.add(dimension);
            }
            if (gauges.isEmpty() && percent >= 0) {
                gauges.add(new Gauge("Progress", percent + "%", percent, 100));
            }
            return new Details(price, action, cooldown, unavailable, status, List.copyOf(gauges), List.copyOf(notes));
        }

        String value(String prefix) {
            return notes.stream().filter(note -> note.startsWith(prefix)).findFirst()
                    .map(note -> note.substring(prefix.length())).orElse("");
        }

        private static boolean isPrice(String label) {
            return switch (label) {
                case "price", "unit price", "pays", "cost", "stake", "total", "net payout", "you get", "you receive",
                     "buys at", "balance", "reward", "coins", "now", "held in escrow", "winner receives" -> true;
                default -> false;
            };
        }

        private static Gauge gauge(String line) {
            Matcher ratio = RATIO.matcher(line);
            if (ratio.matches()) {
                String label = ratio.group(1);
                if (label != null && label.toLowerCase(Locale.ROOT).contains("reroll")) {
                    return null;
                }
                long amount = Long.parseLong(ratio.group(2).replace(",", ""));
                long max = Long.parseLong(ratio.group(3).replace(",", ""));
                String value = ratio.group(2) + "/" + ratio.group(3);
                String unit = ratio.group(4) == null ? "" : ratio.group(4);
                return label != null ? new Gauge(label, value + unit, amount, max)
                    : new Gauge(unit.isEmpty() ? "Progress" : unit.strip(), value, amount, max);
            }
            if (line.startsWith("Wanted: ")) {
                Matcher wanted = WANTED.matcher(line.substring("Wanted: ".length()));
                if (wanted.matches()) {
                    long max = Long.parseLong(wanted.group(2));
                    long filled = max - Long.parseLong(wanted.group(1));
                    return new Gauge("Filled", filled + "/" + max, filled, max);
                }
            }
            return null;
        }

        private static String verb(String line) {
            return capitalized(CLICK_TO.matcher(line).replaceFirst("").replaceAll("^\\[|]$", "").strip());
        }

        private static String capitalized(String value) {
            return value.isEmpty() ? "" : Character.toUpperCase(value.charAt(0)) + value.substring(1);
        }

        private static Status status(String line) {
            String lower = line.toLowerCase(Locale.ROOT);
            Tone tone = null;
            if (startsWithAny(lower, "closed", "sold out: ", "requires level", "not for sale", "the economy is unavailable", "you don't have permission")) {
                tone = Tone.BAD;
            } else if (lower.equals("tracked") || lower.startsWith("equipped")) {
                tone = Tone.ACTIVE;
            } else if (lower.equals("completed") || lower.equals("claimed") || startsWithAny(lower, "claimed today", "ready to teleport", "maximum level")) {
                tone = Tone.GOOD;
            } else if (List.of("featured", "tomorrow", "upcoming", "come back tomorrow").contains(lower)
                    || startsWithAny(lower, "owned", "featured until", "not claimed", "ready in", "expires in")) {
                tone = Tone.IDLE;
            }
            return tone == null ? null : new Status(line, tone);
        }

        private static boolean startsWithAny(String value, String... prefixes) {
            for (String prefix : prefixes) {
                if (value.startsWith(prefix)) {
                    return true;
                }
            }
            return false;
        }
    }

    private static final class Painter {
        private final GuiGraphics g;
        private final Font font;
        private final MenuKind kind;
        private final String name;
        private final Details details;
        private final ItemStack stack;
        private final boolean icon;
        private final boolean count;
        private final boolean hovered;
        private final boolean unavailable;
        private final boolean blocked;
        private final int x;
        private final int y;
        private final int w;
        private final int h;
        private final int free;
        private final int right;
        private final int bottom;

        Painter(GuiGraphics g, Font font, MenuKind kind, String name, Details details, MenuLayout.Cell cell, ItemStack stack, boolean icon,
                boolean count, boolean hovered, int reserved) {
            this.g = g;
            this.font = UiFonts.select(font);
            this.kind = kind;
            this.name = name;
            this.details = details;
            this.stack = stack;
            this.icon = icon;
            this.count = count;
            this.unavailable = !details.unavailable().isEmpty();
            this.hovered = hovered && !unavailable;
            this.blocked = unavailable || details.status() != null && details.status().tone() == Tone.BAD;
            this.x = cell.x();
            this.y = cell.y();
            this.w = cell.width();
            this.h = cell.height();
            this.free = h - reserved;
            this.right = x + w;
            this.bottom = y + h;
        }

        void draw(MenuKind.Role role) {
            switch (role) {
                case SIDEBAR -> sidebar();
                case CONTROL -> control();
                case CARD -> card();
                case HIDDEN -> { }
            }
        }

        private void sidebar() {
            boolean selected = stack.hasFoil();
            if (hovered || selected) {
                UiPalette.tile(g, x, y, w, h, hovered);
            }
            if (selected) {
                marker(UiPalette.CYAN);
            }
            int color = hovered || selected ? UiPalette.TEXT : UiPalette.MUTED;
            if (w < NARROW) {
                buttonText(w - 2, color);
                return;
            }
            MenuLabels.Toggle toggle = MenuLabels.Toggle.parse(name);
            int textY = y + (h - GLYPH) / 2;
            int room = w - 10;
            if (toggle != null) {
                room -= toggleState(toggle, textY) + 4;
                text(firstFitting(toggleLabels(toggle.label()), room), x + 5, textY, color);
                return;
            }
            Line trailing = !details.price().isEmpty() ? price()
                    : new Line(details.notes().size() == 1 ? details.notes().getFirst() : "", UiPalette.MUTED);
            int trailingWidth = font.width(trailing.text());
            if (font.width(name) + 6 + trailingWidth <= room) {
                text(trailing, right - 5 - trailingWidth, textY, trailingWidth);
            }
            text(label(room), x + 5, textY, color);
        }

        private int toggleState(MenuLabels.Toggle toggle, int textY) {
            String state = toggle.on() ? "ON" : "OFF";
            text(state, right - 5 - font.width(state), textY, toggle.on() ? UiPalette.CYAN : UiPalette.MUTED);
            return font.width(state);
        }

        private void control() {
            boolean danger = name.equals("Remove listing");
            boolean confirm = stack.is(Items.LIME_CONCRETE);
            int highlight = danger ? UiPalette.RED : UiPalette.CYAN;
            UiPalette.tile(g, x, y, w, h, hovered);
            if (confirm) {
                tint();
            }
            if (hovered) {
                g.renderOutline(x, y, w, h, highlight);
            }
            MenuLabels.Toggle toggle = MenuLabels.Toggle.parse(name);
            if (toggle == null || w < NARROW) {
                buttonText(w - 4, disabled() ? UiPalette.DISABLED : hovered || confirm ? highlight : UiPalette.TEXT);
                return;
            }
            int textY = y + (h - GLYPH) / 2;
            int room = w - 14 - toggleState(toggle, textY);
            text(firstFitting(toggleLabels(toggle.label()), room), x + 5, textY, hovered ? highlight : UiPalette.TEXT);
        }

        private void buttonText(int room, int color) {
            String label = label(room);
            text(label, x + (w - font.width(label)) / 2, y + (h - GLYPH) / 2, color);
        }

        private String label(int room) {
            return firstFitting(MenuLabels.button(name, details.notes()), room);
        }

        private String firstFitting(List<String> labels, int room) {
            return labels.stream().filter(label -> font.width(label) <= room).findFirst()
                    .orElseGet(() -> room < NARROW ? font.plainSubstrByWidth(labels.getLast(), room) : fit(labels.getLast(), room));
        }

        private boolean disabled() {
            return blocked || stack.is(Items.GRAY_DYE) || stack.is(Items.GRAY_CONCRETE);
        }

        private void card() {
            if (kind == MenuKind.DAILY && h >= DAY_STRIP + LINE + 1 && DAY.matcher(name).matches()) {
                calendarDay();
            } else if (icon) {
                pictureCard();
            } else {
                textCard();
            }
        }

        private void pictureCard() {
            frame();
            boolean hasFooter = !details.price().isEmpty() || !details.action().isEmpty();
            if (w < 64 || h < ICON_BOX + 4) {
                item(x + (w - ICON) / 2, y + (h - ICON) / 2);
                if (!details.gauges().isEmpty()) {
                    Gauge gauge = details.gauges().getFirst();
                    bar(x + 2, bottom - 3, w - 3, 2, 1, gauge.fraction(), gaugeColor(gauge));
                }
            } else if (hasFooter && h >= FULL_HEIGHT + (details.gauges().isEmpty() ? 0 : GAUGE + 2) + (blocked ? LINE : 0)) {
                full();
            } else {
                row();
            }
        }

        private void textCard() {
            Badge badge = kind == MenuKind.LEVELING ? Badge.of(details) : null;
            if (unavailable) {
                unavailableButton();
            } else if (badge != null) {
                frame();
                badgeCard(badge);
            } else if (kind == MenuKind.LEVELING && !details.gauges().isEmpty() && !details.price().isEmpty()) {
                frame();
                challenge(details.gauges().getFirst());
            } else if (details.gauges().isEmpty() && stack.is(Items.BARRIER)) {
                message();
            } else if (details.gauges().isEmpty() && details.notes().isEmpty() && details.status() == null && details.cooldown().isEmpty()) {
                actionButton();
            } else {
                frame();
                row();
            }
        }

        private void message() {
            List<Line> lines = new ArrayList<>();
            wrap(name, w - 8, 2).forEach(part -> lines.add(new Line(part, UiPalette.MUTED)));
            details.notes().forEach(note -> lines.add(new Line(note, UiPalette.DISABLED)));
            stacked(lines);
        }

        private void actionButton() {
            // Without its item, a chosen quantity or stake would look like any other option.
            boolean selected = stack.hasFoil() || stack.is(Items.LIME_DYE) || stack.is(Items.GOLD_BLOCK);
            boolean lit = hovered && !disabled();
            if (disabled()) {
                dimmed();
            } else {
                UiPalette.tile(g, x, y, w, h, hovered);
            }
            if (selected) {
                tint();
            }
            if (lit) {
                g.renderOutline(x, y, w, h, UiPalette.CYAN);
            }
            if (selected) {
                marker(UiPalette.CYAN);
            }
            // A shop button such as "Items per purchase: 16" means nothing without its words.
            List<String> title = kind == MenuKind.SHOP
                    ? wrap(MenuLabels.button(name, details.notes()).getFirst(), w - 8, Math.max(1, (h - 2) / LINE)) : List.of(label(w - 8));
            int color = disabled() ? UiPalette.DISABLED : lit ? UiPalette.CYAN : UiPalette.TEXT;
            List<Line> lines = new ArrayList<>();
            title.forEach(part -> lines.add(new Line(part, color)));
            if (!details.price().isEmpty()) {
                lines.add(price());
            } else if (!details.action().isEmpty()) {
                lines.add(new Line(details.action(), UiPalette.MUTED));
            }
            stacked(lines);
        }

        private void unavailableButton() {
            frame();
            int capacity = Math.max(2, (h - 2) / LINE);
            List<String> reason = wrap(details.unavailable(), w - 8, capacity - 1);
            List<Line> lines = new ArrayList<>();
            wrap(name, w - 8, capacity - reason.size()).forEach(part -> lines.add(new Line(part, UiPalette.DISABLED)));
            reason.forEach(part -> lines.add(new Line(part, UiPalette.MUTED)));
            if (!details.price().isEmpty()) {
                lines.add(price());
            }
            details.notes().forEach(note -> lines.add(new Line(note, UiPalette.DISABLED)));
            stacked(lines);
        }

        private void stacked(List<Line> lines) {
            int shown = Mth.clamp((h - 2) / LINE, 1, lines.size());
            int lineY = y + (h - shown * LINE + LINE - GLYPH) / 2;
            for (Line line : lines.subList(0, shown)) {
                centered(line, lineY);
                lineY += LINE;
            }
        }

        private void badgeCard(Badge badge) {
            int left = x + 6;
            int room = w - 11;
            int lockWidth = badge.locked() ? LOCK + 3 : 0;
            String label = fit(badge.text(), room - lockWidth);
            int badgeWidth = font.width(label) + lockWidth;
            boolean beside = h < LINE + BADGE + 4;
            int badgeLeft = beside ? right - 5 - badgeWidth : left;
            int badgeTop = beside ? y + (h - BADGE) / 2 : bottom - BADGE - 2;
            if (beside) {
                text(fit(name, room - badgeWidth - 4), left, y + (h - GLYPH) / 2, titleColor());
            } else {
                List<String> title = wrap(name, room, Math.max(1, (badgeTop - y - 2) / LINE));
                int lineY = y + 1 + (badgeTop - y - title.size() * LINE) / 2;
                for (String part : title) {
                    text(part, left, lineY, titleColor());
                    lineY += LINE;
                }
                int trailingWidth = font.width(badge.trailing());
                if (trailingWidth <= room - badgeWidth - 4) {
                    text(badge.trailing(), right - 5 - trailingWidth, badgeTop + 1, hovered && !blocked ? UiPalette.CYAN : UiPalette.MUTED);
                }
            }
            int color = badge.tone().color;
            if (badge.locked()) {
                lock(badgeLeft, badgeTop + 1, color);
            }
            text(label, badgeLeft + lockWidth, badgeTop + 1, color);
        }

        private void lock(int left, int top, int color) {
            g.renderOutline(left + 1, top, LOCK - 2, 5, color);
            g.fill(left, top + 3, left + LOCK, top + 8, color);
            g.fill(left + 3, top + 4, left + 4, top + 6, UiPalette.BACKDROP);
        }

        private void challenge(Gauge gauge) {
            int left = x + 6;
            int room = w - 11;
            boolean reward = free >= CHALLENGE_HEIGHT;
            String value = firstFitting(List.of(gauge.value(), gauge.percent()), room / 2);
            List<String> title = wrap(name, room - font.width(value) - 4, reward ? 1 + (free - CHALLENGE_HEIGHT) / LINE : 1);
            int height = title.size() * LINE + 4 + (reward ? LINE : 0);
            int lineY = y + Math.max(1, (free - height) / 2);
            text(value, right - 5 - font.width(value), lineY, valueColor(gauge));
            for (String part : title) {
                text(part, left, lineY, titleColor());
                lineY += LINE;
            }
            bar(left, lineY, room, 3, 1, gauge.fraction(), blocked ? UiPalette.DISABLED : gaugeColor(gauge));
            if (!reward) {
                return;
            }
            lineY += 5;
            Status status = details.status();
            String state = status == null ? "" : status.text().split(" - ")[0];
            int stateWidth = font.width(state);
            if (status != null) {
                text(state, right - 5 - stateWidth, lineY, status.tone().color);
            }
            int rewardRoom = room - stateWidth - 4;
            String tier = details.value("Tier: ");
            Line tiered = price().and(tier);
            boolean joined = !tier.isEmpty() && font.width(tiered.text()) <= rewardRoom;
            text(joined ? tiered : price(), left, lineY, rewardRoom);
        }

        void summary(int slot) {
            switch (slot) {
                case 10 -> {
                    String streak = details.value("Login streak: ");
                    UiPalette.tile(g, x, y, w, h, false);
                    boolean claimed = details.status() != null && details.status().tone() == Tone.GOOD;
                    List<Line> lines = new ArrayList<>();
                    if (details.status() != null) {
                        String full = details.status().text();
                        lines.add(new Line(firstFitting(List.of(full, claimed ? "Claimed" : "Not claimed"), w - 8), details.status().tone().color));
                    }
                    lines.add(new Line(firstFitting(List.of("Login streak: " + streak, "Streak: " + streak, streak), w - 8), UiPalette.TEXT));
                    stacked(lines);
                }
                case 12 -> {
                    String remaining = details.value("Remaining today: ");
                    experience(List.of(remaining + " left today", remaining + " left"));
                }
                case 14 -> experience(details.status() != null ? List.of(details.status().text(), "Max level") : details.notes());
                case 16 -> challengeHeader();
                default -> throw new IllegalArgumentException("Not a summary slot: " + slot);
            }
        }

        private void experience(List<String> remaining) {
            UiPalette.tile(g, x, y, w, h, false);
            int left = x + 5;
            int room = w - 10;
            if (details.gauges().isEmpty()) {
                buttonLine(remaining);
                return;
            }
            Gauge gauge = details.gauges().getFirst();
            int valueWidth = font.width(gauge.value());
            boolean roomy = h >= 2 * LINE + 8;
            boolean barred = h >= LINE + 6;
            int height = (roomy ? 2 * LINE : LINE) + (barred ? 5 : 0);
            int lineY = y + Math.max(1, (h - height + 1) / 2);
            String first = roomy ? fit(gauge.label(), room - valueWidth - 4) : firstFitting(remaining, room);
            text(first, left, lineY, roomy ? UiPalette.MUTED : UiPalette.TEXT);
            if (font.width(first) + 4 + valueWidth <= room) {
                text(gauge.value(), left + room - valueWidth, lineY, roomy ? UiPalette.TEXT : UiPalette.MUTED);
            }
            if (barred) {
                bar(left, lineY + LINE, room, 4, room >= XP_SEGMENTS * 3 ? XP_SEGMENTS : 1, gauge.fraction(), gaugeColor(gauge));
            }
            if (roomy) {
                text(firstFitting(remaining, room), left, lineY + LINE + 6, UiPalette.TEXT);
            }
        }

        private void buttonLine(List<String> labels) {
            if (!labels.isEmpty()) {
                centered(firstFitting(labels, w - 8), y + (h - GLYPH) / 2, details.status() == null ? UiPalette.TEXT : details.status().tone().color);
            }
        }

        private void challengeHeader() {
            ChallengeHeader header = ChallengeHeader.of(details);
            int textY = y + (h - GLYPH) / 2;
            String title = fit(header.title(), w);
            text(title, x, textY, UiPalette.TEXT);
            int room = w - font.width(title) - 8;
            header.rerolls().stream().filter(label -> font.width(label) <= room).findFirst()
                    .ifPresent(label -> text(label, right - font.width(label), textY, UiPalette.MUTED));
            g.fill(x, bottom - 1, right, bottom, UiPalette.BORDER);
        }

        private void frame() {
            if (unavailable) {
                dimmed();
                return;
            }
            UiPalette.tile(g, x, y, w, h, hovered);
            if (hovered) {
                g.renderOutline(x, y, w, h, UiPalette.CYAN);
            }
            if (kind == MenuKind.LIMITS && details.gauges().stream().anyMatch(gauge -> gauge.fraction() >= 1)) {
                marker(UiPalette.RED);
            } else if (details.status() != null && details.status().tone() != Tone.IDLE) {
                marker(details.status().tone().color);
            }
        }

        private void marker(int color) {
            g.fill(x, y, x + 2, bottom, color);
        }

        private void dimmed() {
            g.fill(x, y, right, bottom, alpha(UiPalette.RAISED, 0x80));
        }

        private void tint() {
            g.fill(x, y, right, bottom, alpha(UiPalette.CYAN, 0x30));
        }

        private int titleColor() {
            return blocked ? UiPalette.MUTED : UiPalette.TEXT;
        }

        private void row() {
            int textX = x + 7;
            if (icon) {
                item(x + 7, y + (free - ICON) / 2);
                textX = x + 5 + ICON_BOX + 5;
            }
            int room = right - 5 - textX;
            int priceWidth = font.width(details.price());
            boolean priceRight = !details.price().isEmpty() && room - priceWidth >= 72;
            if (priceRight) {
                text(price(), right - 5 - priceWidth, y + (free - GLYPH) / 2, priceWidth);
                room -= priceWidth + 6;
            }

            boolean showGauges = !details.gauges().isEmpty() && free >= LINE + GAUGE + 4;
            int capacity = Math.max(1, (free - 2 - (showGauges ? GAUGE + 2 : 0)) / LINE);
            List<Line> lines = facts(!priceRight, room);
            List<String> title = wrap(name, room, lines.isEmpty() ? capacity : Math.max(1, capacity - 1));
            int extra = Math.min(lines.size(), capacity - title.size());
            int height = (title.size() + extra) * LINE + (showGauges ? GAUGE : GLYPH - LINE);
            int lineY = y + (free - height) / 2;
            for (String part : title) {
                text(part, textX, lineY, titleColor());
                lineY += LINE;
            }
            for (Line line : lines.subList(0, extra)) {
                text(line, textX, lineY, room);
                lineY += LINE;
            }
            if (showGauges) {
                gauges(textX, lineY, room);
            }
        }

        private List<Line> facts(boolean withPrice, int room) {
            // What stops a player matters more than the price, so it takes the first free line.
            List<Line> lines = new ArrayList<>(blocked ? state(room) : List.of());
            Line terms = price().and(details.cooldown());
            boolean priced = withPrice && !details.price().isEmpty();
            boolean joined = priced && !details.cooldown().isEmpty() && font.width(terms.text()) <= room;
            if (joined) {
                lines.add(terms);
            } else if (priced) {
                lines.add(price());
            }
            if (!joined && !details.cooldown().isEmpty()) {
                lines.add(new Line(details.cooldown(), UiPalette.MUTED));
            }
            if (!blocked) {
                lines.addAll(state(room));
            }
            details.notes().forEach(note -> lines.add(new Line(note, UiPalette.MUTED)));
            if (!details.action().isEmpty()) {
                lines.add(new Line(details.action(), hovered ? UiPalette.CYAN : UiPalette.MUTED));
            }
            return lines;
        }

        private List<Line> state(int room) {
            List<Line> lines = new ArrayList<>();
            if (unavailable) {
                lines.add(new Line(details.unavailable(), UiPalette.MUTED));
            }
            if (details.status() != null) {
                lines.add(new Line(firstFitting(statusLabels(details.status().text()), room), details.status().tone().color));
            }
            return lines;
        }

        private void full() {
            int scale = w >= 132 && h >= 60 && details.gauges().isEmpty() ? 2 : 1;
            int size = ICON * scale + 4;
            int left = x + 5;
            int top = y + 4;
            item(left + 2, top + 2, scale);

            int textX = left + size + 5;
            int textWidth = right - 5 - textX;
            List<String> title = wrap(name, textWidth, 2);
            for (int i = 0; i < title.size(); i++) {
                text(title.get(i), textX, top + 1 + i * LINE, titleColor());
            }
            int width = right - 5 - left;
            boolean beside = (title.size() + 1) * LINE <= size;
            List<Line> lines = state(beside ? textWidth : width);
            details.notes().forEach(note -> lines.add(new Line(note, UiPalette.MUTED)));
            for (int used = title.size(); (used + 1) * LINE <= size && !lines.isEmpty(); used++) {
                Line line = lines.removeFirst();
                text(line, textX, top + 1 + used * LINE, textWidth);
            }

            int bodyBottom = bottom - FOOTER - 2;
            int lineY = top + size + 2;
            if (!details.gauges().isEmpty()) {
                gauges(left, lineY, width);
                lineY += GAUGE + 2;
            }
            for (Line line : lines) {
                if (lineY + GLYPH > bodyBottom) {
                    break;
                }
                text(line, left, lineY, width);
                lineY += LINE;
            }
            footer(left, width);
        }

        private void footer(int left, int width) {
            int top = bottom - FOOTER;
            g.fill(left, top - 1, left + width, top, UiPalette.BACKDROP);
            int textY = top + 2;
            int room = width;
            if (!details.price().isEmpty()) {
                text(price(), left, textY, width);
                room -= font.width(fit(details.price(), width)) + 8;
            }
            String trailing = kind == MenuKind.RTP && !details.cooldown().isEmpty() ? details.cooldown() : details.action();
            int color = hovered ? UiPalette.CYAN : UiPalette.MUTED;
            if (details.price().isEmpty()) {
                text(fit(trailing, room), left, textY, color);
            } else if (font.width(trailing) <= room) {
                text(trailing, left + width - font.width(trailing), textY, color);
            }
        }

        private Line price() {
            return blocked ? new Line(details.price(), UiPalette.MUTED) : new Line(priceParts(details.price()));
        }

        private void calendarDay() {
            Status status = details.status();
            boolean claimable = details.action().equals("Claim");
            boolean claimed = status != null && status.tone() == Tone.GOOD;
            int state = claimable ? UiPalette.CYAN : status == null ? UiPalette.MUTED : status.tone().color;
            UiPalette.tile(g, x, y, w, h, hovered);
            if (claimable) {
                g.fill(x, y, right, y + DAY_STRIP, state);
            }
            if (hovered) {
                g.renderOutline(x, y, w, h, UiPalette.CYAN);
            }
            centered(name, y + 2, claimable ? UiPalette.BACKDROP : state);

            List<Line> lines = new ArrayList<>();
            if (!details.price().isEmpty()) {
                lines.add(claimed ? new Line(details.price(), UiPalette.MUTED) : price());
            }
            if (claimable) {
                lines.add(new Line("Claim", state));
            } else if (status != null) {
                lines.add(new Line(claimed ? firstFitting(List.of(status.text(), "✓"), w - 4) : status.text(), state));
            }
            String milestone = details.value("Milestone bonus: ");
            if (!milestone.isEmpty()) {
                lines.add(Math.min(1, lines.size()), new Line("+" + milestone, claimed ? UiPalette.MUTED : UiPalette.GOLD));
            }
            int shown = Math.min(lines.size(), (h - DAY_STRIP - 1) / LINE);
            int lineY = y + DAY_STRIP + (h - DAY_STRIP - shown * LINE + LINE - GLYPH) / 2;
            for (Line line : lines.subList(0, shown)) {
                centered(line, lineY);
                lineY += LINE;
            }
        }

        private int gaugeColor(Gauge gauge) {
            return MenuPainter.gaugeColor(kind, gauge.fraction());
        }

        private int valueColor(Gauge gauge) {
            return gauge.fraction() < 1 ? UiPalette.TEXT : gaugeColor(gauge);
        }

        private void gauges(int left, int top, int width) {
            int columns = Math.min(details.gauges().size(), kind == MenuKind.LIMITS || width >= 180 ? 2 : 1);
            int columnWidth = (width - (columns - 1) * 8) / columns;
            for (int i = 0; i < columns; i++) {
                gauge(details.gauges().get(i), left + i * (columnWidth + 8), top, columnWidth);
            }
        }

        private void gauge(Gauge gauge, int left, int top, int width) {
            String value = fit(gauge.value(), width);
            int valueWidth = font.width(value);
            if (font.width(gauge.label()) <= width - valueWidth - 4) {
                text(gauge.label(), left, top, UiPalette.MUTED);
            }
            text(value, left + width - valueWidth, top, valueColor(gauge));
            int segments = switch (kind) {
                case LEVELING -> XP_SEGMENTS;
                case LIMITS -> gauge.max() >= 2 && gauge.max() <= MAX_PIPS ? (int) gauge.max() : 1;
                default -> 1;
            };
            bar(left, top + LINE, width, 4, width >= segments * 3 ? segments : 1, gauge.fraction(), gaugeColor(gauge));
        }

        private void bar(int left, int top, int width, int height, int segments, double fraction, int color) {
            for (int i = 0; i < segments; i++) {
                int from = left + i * (width + 1) / segments;
                int to = left + (i + 1) * (width + 1) / segments - 1;
                double filled = Mth.clamp(fraction * segments - i, 0, 1);
                g.fill(from, top, to, top + height, UiPalette.BACKDROP);
                g.fill(from, top, from + (int) Math.round((to - from) * filled), top + height, color);
            }
        }

        private void item(int left, int top) {
            item(left, top, 1);
        }

        private void item(int left, int top, int scale) {
            g.pose().pushPose();
            // Items sit at z 150, so a scaled icon is pulled back to stay below tooltips at z 400.
            g.pose().translate(left, top, -150F * (scale - 1));
            g.pose().scale(scale, scale, scale);
            g.renderItem(stack, 0, 0);
            g.renderItemDecorations(font, stack, 0, 0, count ? null : "");
            g.pose().popPose();
        }

        private void text(String value, int left, int top, int color) {
            if (!value.isEmpty()) {
                g.drawString(font, value, left, top, color, false);
            }
        }

        private void text(Line line, int left, int top, int room) {
            String fitted = fit(line.text(), room);
            int start = 0;
            int partLeft = left;
            for (int i = 0; i < line.parts().size(); i++) {
                Part part = line.parts().get(i);
                boolean last = i == line.parts().size() - 1;
                int end = last ? fitted.length() : Math.min(start + part.text().length(), fitted.length());
                String shown = fitted.substring(start, end);
                text(shown, partLeft, top, part.color());
                partLeft += font.width(shown);
                start = end;
            }
        }

        private void centered(String value, int top, int color) {
            centered(new Line(value, color), top);
        }

        private void centered(Line line, int top) {
            int room = w - 4;
            text(line, x + (w - font.width(fit(line.text(), room))) / 2, top, room);
        }

        private String fit(String value, int maxWidth) {
            if (font.width(value) <= maxWidth) {
                return value;
            }
            int room = maxWidth - font.width(ELLIPSIS);
            if (kind == MenuKind.SHOP) {
                return shorter(value).stream().filter(text -> font.width(text) <= maxWidth).findFirst()
                        .orElseGet(() -> room < 0 ? "" : wholeWords(value, maxWidth, room));
            }
            return room < 0 ? "" : font.plainSubstrByWidth(value, room).stripTrailing() + ELLIPSIS;
        }

        /** Cuts between words, and inside one only when it holds no number. */
        private String wholeWords(String value, int maxWidth, int room) {
            String cut = font.plainSubstrByWidth(value, room);
            int end = value.charAt(cut.length()) == ' ' ? cut.length() : cut.lastIndexOf(' ');
            if (end > 0) {
                return cut.substring(0, end).stripTrailing() + ELLIPSIS;
            }
            String first = value.split(" ", 2)[0];
            if (font.width(first) <= maxWidth && !first.endsWith(":")) {
                return first;
            }
            return first.chars().anyMatch(Character::isDigit) ? ELLIPSIS : cut + ELLIPSIS;
        }

        private List<String> wrap(String value, int maxWidth, int maxLines) {
            if (maxLines == 1 || maxWidth <= 0 || font.width(value) <= maxWidth) {
                return List.of(fit(value, maxWidth));
            }
            String head = font.getSplitter().splitLines(value, maxWidth, Style.EMPTY).getFirst().getString();
            List<String> lines = new ArrayList<>();
            lines.add(head);
            lines.addAll(wrap(value.substring(head.length()).strip(), maxWidth, maxLines - 1));
            return lines;
        }
    }
}
