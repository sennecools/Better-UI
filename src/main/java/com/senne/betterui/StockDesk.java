package com.senne.betterui;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import org.jetbrains.annotations.Nullable;

/** What "Manage listing" offers. A button counts only when the server names it as expected; the rest is missing. A single item has no amounts. */
record StockDesk(ShopFacts item, boolean single, boolean canPrice, boolean canBundle, @Nullable Feature feature, boolean processing,
        boolean back, boolean remove, Map<Way, Map<Amount, Offer>> offers) {
    static final int ITEM = 4;
    static final int PRICE = 16;
    static final int BUNDLE = 18;
    static final int FEATURE = 25;
    static final int BACK = 27;
    static final int REMOVE = 34;

    private static final int NONE = -1;
    private static final int UNKNOWN = -1;
    private static final int CLOCK = 31;
    private static final String BUSY = "Processing...";
    private static final String REFUSAL = "Unavailable: ";
    private static final String OLD_REFUSAL = " unavailable";
    private static final String NOT_NOW = "Not possible right now";
    private static final String OUTDATED = "Go back and open this again";
    private static final Pattern CARRIED = Pattern.compile("you have (?:none|only (\\d{1,18}))");

    enum Way {
        TAKE(19, "Withdraw "), ADD(10, "Restock ");

        private final int first;
        private final String verb;

        Way(int first, String verb) {
            this.first = first;
            this.verb = verb;
        }
    }

    enum Amount {
        ONE("(1)(?: item)?"),
        SIXTEEN("(16)(?: items)?"),
        SIXTY_FOUR("(64)(?: items)?"),
        ALL("all(?: \\((\\d{1,18})\\))?"),
        TYPED("custom amount");

        private final Pattern label;

        Amount(String label) {
            this.label = Pattern.compile(label);
        }
    }

    /** One button for an amount. The refusal is the server's reason, empty on servers up to 2.1.0. */
    record Offer(boolean possible, long count, String refusal) {
        private static final Pattern LIMIT = Pattern.compile("Up to (\\d{1,18}) items?");

        @Nullable
        private static Offer of(@Nullable MenuEntry entry, Way way, Amount amount) {
            if (entry == null) {
                return null;
            }
            String name = MenuPainter.clean(entry.name());
            boolean refusedByName = name.endsWith(OLD_REFUSAL);
            String label = refusedByName ? name.substring(0, name.length() - OLD_REFUSAL.length()) : name;
            Matcher matcher = amount.label.matcher(label.startsWith(way.verb) ? label.substring(way.verb.length()) : "");
            if (!matcher.matches()) {
                return null;
            }
            List<String> lore = lines(entry);
            String refusal = fact(lore, REFUSAL);
            boolean possible = !refusedByName && refusal.isEmpty();
            return new Offer(possible, count(amount, matcher, lore, possible), refusal);
        }

        private static long count(Amount amount, Matcher label, List<String> lore, boolean possible) {
            if (amount == Amount.TYPED) {
                return lore.stream().map(LIMIT::matcher).filter(Matcher::matches).findFirst()
                        .map(limit -> Long.parseLong(limit.group(1))).orElse((long) UNKNOWN);
            }
            if (label.group(1) != null) {
                return Long.parseLong(label.group(1));
            }
            // The server leaves the number out of a refused "all" because it is zero.
            return possible ? UNKNOWN : 0;
        }
    }

    /** Putting the listing on top. The slot is -1 when that is not possible; until is local time, empty when not active. */
    record Feature(int slot, boolean active, String price, String title, String until) {
        private static final DateTimeFormatter SERVER_TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm 'UTC'", Locale.ROOT);
        private static final DateTimeFormatter LOCAL_TIME = DateTimeFormatter.ofPattern("d MMM HH:mm", Locale.ENGLISH);
        private static final Pattern DURATION = Pattern.compile("(\\d{1,9})([hm]) (\\d{1,2})([ms])");
        private static final long MINUTE = 60;
        private static final long HOUR = 60 * MINUTE;
        private static final long DAY = 24 * HOUR;

        @Nullable
        private static Feature of(@Nullable MenuEntry entry, ZoneId zone) {
            if (entry == null) {
                return null;
            }
            List<String> lore = lines(entry);
            return switch (MenuPainter.clean(entry.name())) {
                case "Already featured" -> new Feature(NONE, true, "", "On top", local(fact(lore, "Until "), zone));
                case "Feature listing" -> new Feature(fact(lore, REFUSAL).isEmpty() ? FEATURE : NONE, false,
                        fact(lore, "Price: "), title(fact(lore, "Lasts ")), "");
                default -> null;
            };
        }

        private static String local(String time, ZoneId zone) {
            try {
                return LocalDateTime.parse(time, SERVER_TIME).atZone(ZoneOffset.UTC).withZoneSameInstant(zone).format(LOCAL_TIME);
            } catch (DateTimeParseException unreadable) {
                return time;
            }
        }

        private static String title(String duration) {
            return duration.isEmpty() ? "Put on top" : "Put on top for " + spelledOut(duration);
        }

        private static String spelledOut(String duration) {
            Matcher parts = DURATION.matcher(duration);
            if (!parts.matches()) {
                return duration;
            }
            boolean hours = parts.group(2).equals("h");
            if (hours != parts.group(4).equals("m")) {
                return duration;
            }
            long seconds = Long.parseLong(parts.group(1)) * (hours ? HOUR : MINUTE)
                    + Long.parseLong(parts.group(3)) * (hours ? MINUTE : 1);
            if (seconds == DAY) {
                return "a day";
            }
            if (seconds > 0 && seconds % DAY == 0) {
                return units(seconds / DAY, "day");
            }
            List<String> units = new ArrayList<>();
            add(units, seconds / HOUR, "hour");
            add(units, seconds % HOUR / MINUTE, "minute");
            add(units, seconds % MINUTE, "second");
            return units.isEmpty() ? duration : String.join(" ", units);
        }

        private static void add(List<String> units, long amount, String unit) {
            if (amount > 0) {
                units.add(units(amount, unit));
            }
        }

        private static String units(long amount, String unit) {
            return amount + " " + unit + (amount == 1 ? "" : "s");
        }
    }

    /** The listed item and the player's own slots, for the picture only: what is possible comes from the server's buttons. */
    static final class Pockets {
        static final int FIRST = 36;
        static final int SLOTS = 36;

        private static final Pattern PRICE_LINE = Pattern.compile("Price: .+ each");

        @Nullable
        private ItemStack icon;
        private ItemStack item = ItemStack.EMPTY;

        /** One of the listed item without the lines of the server. It is shared, so never change it. */
        ItemStack item(IntFunction<ItemStack> stacks) {
            ItemStack current = stacks.apply(ITEM);
            if (current != icon) {
                icon = current;
                item = unmarked(current);
            }
            return item;
        }

        boolean listed(ItemStack stack, IntFunction<ItemStack> stacks) {
            return !stack.isEmpty() && ItemStack.isSameItemSameComponents(stack, item(stacks));
        }

        /** How many of the item the player carries, or -1 when none match although the server says there are some. */
        long held(StockDesk desk, IntFunction<ItemStack> stacks) {
            long held = 0;
            for (int slot = FIRST; slot < FIRST + SLOTS; slot++) {
                ItemStack stack = stacks.apply(slot);
                if (listed(stack, stacks)) {
                    held += stack.getCount();
                }
            }
            return held == 0 && desk.playerHasSome() ? UNKNOWN : held;
        }

        private static ItemStack unmarked(ItemStack icon) {
            ItemStack item = icon.copyWithCount(1);
            List<Component> lore = icon.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines();
            // The item's own lore comes first and can contain the same line.
            for (int i = lore.size() - 1; i >= 0; i--) {
                if (PRICE_LINE.matcher(MenuPainter.clean(lore.get(i).getString())).matches()) {
                    item.set(DataComponents.LORE, new ItemLore(List.copyOf(lore.subList(0, i))));
                    break;
                }
            }
            return item;
        }
    }

    /** Null when this is not one of the player's listings, such as "No longer available". */
    @Nullable
    static StockDesk of(List<MenuEntry> entries) {
        return of(entries, ZoneId.systemDefault());
    }

    @Nullable
    static StockDesk of(List<MenuEntry> entries, ZoneId zone) {
        Map<Integer, MenuEntry> slots = entries.stream().collect(Collectors.toMap(MenuEntry::slot, Function.identity()));
        ShopFacts item = slots.containsKey(ITEM) ? ShopFacts.of(slots.get(ITEM)) : null;
        if (item == null) {
            return null;
        }
        Map<Way, Map<Amount, Offer>> offers = new EnumMap<>(Way.class);
        for (Way way : Way.values()) {
            Map<Amount, Offer> amounts = new EnumMap<>(Amount.class);
            for (Amount amount : Amount.values()) {
                Offer offer = Offer.of(slots.get(slotOf(way, amount)), way, amount);
                if (offer != null) {
                    amounts.put(amount, offer);
                }
            }
            offers.put(way, amounts);
        }
        return new StockDesk(item, ShopView.Offer.of(slots.get(ITEM)).single(), shows(slots.get(PRICE), "Change price"),
                shows(slots.get(BUNDLE), "Items per purchase: " + item.terms().bundleSize()),
                Feature.of(slots.get(FEATURE), zone), shows(slots.get(CLOCK), BUSY), shows(slots.get(BACK), "Back"),
                shows(slots.get(REMOVE), "Remove listing"), offers);
    }

    /** The slot to click, or -1 when it is missing, not possible or the server is still busy. */
    int slot(Way way, Amount amount) {
        return !processing && possible(way, amount) ? slotOf(way, amount) : NONE;
    }

    /** The number of items the server names, also when it refuses them, or -1 when it names none. */
    long count(Way way, Amount amount) {
        Offer offer = offers.get(way).get(amount);
        return offer == null ? UNKNOWN : offer.count();
    }

    /** Why it is not possible, empty when it is. Held is what the player carries now, or -1 when that is unknown. */
    String reason(Way way, Amount amount, long held) {
        if (processing) {
            return BUSY;
        }
        if (possible(way, amount)) {
            return "";
        }
        Offer offer = offers.get(way).get(amount);
        if (offer == null && amount == Amount.TYPED) {
            offer = offers.get(way).get(Amount.ALL);
        }
        if (offer == null || offer.possible()) {
            return NOT_NOW;
        }
        if (offer.refusal().isEmpty()) {
            return way == Way.ADD ? "Not enough with you, or your shop is full" : shortage(offer.count());
        }
        Matcher carried = CARRIED.matcher(offer.refusal());
        if (way == Way.ADD && held >= 0 && carried.matches()
                && held != (carried.group(1) == null ? 0 : Long.parseLong(carried.group(1)))) {
            return OUTDATED;
        }
        return offer.refusal().substring(0, 1).toUpperCase(Locale.ROOT) + offer.refusal().substring(1);
    }

    /** The amount to start with. A server that is still busy does not change it. */
    Amount firstChoice() {
        for (Amount amount : List.of(Amount.SIXTEEN, Amount.ALL)) {
            if (possible(Way.TAKE, amount) || possible(Way.ADD, amount)) {
                return amount;
            }
        }
        return Amount.ONE;
    }

    private boolean possible(Way way, Amount amount) {
        Offer offer = offers.get(way).get(amount);
        return offer != null && offer.possible();
    }

    // Servers up to 2.1.0 give no reason, so there a refusal says nothing about what the player has.
    private boolean playerHasSome() {
        return offers.get(Way.ADD).values().stream()
                .anyMatch(offer -> offer.possible() || !offer.refusal().isEmpty() && !offer.refusal().equals("you have none"));
    }

    private String shortage(long wanted) {
        if (item.stock() == 0) {
            return "Nothing in your shop";
        }
        return item.stock() > 0 && item.stock() < wanted ? "Only " + item.stock() + " in your shop" : NOT_NOW;
    }

    private static int slotOf(Way way, Amount amount) {
        return way.first + amount.ordinal();
    }

    private static boolean shows(@Nullable MenuEntry entry, String name) {
        return entry != null && MenuPainter.clean(entry.name()).equals(name) && fact(lines(entry), REFUSAL).isEmpty();
    }

    private static List<String> lines(MenuEntry entry) {
        return entry.lore().lines().map(MenuPainter::clean).toList();
    }

    private static String fact(List<String> lines, String prefix) {
        return lines.stream().filter(line -> line.startsWith(prefix)).findFirst()
                .map(line -> line.substring(prefix.length())).orElse("");
    }
}
