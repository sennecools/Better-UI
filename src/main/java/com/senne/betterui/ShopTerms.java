package com.senne.betterui;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.Nullable;

/** The terms of one shop listing, read from the lore of its icon. Without the marker the icon count is stock. */
record ShopTerms(List<String> itemLore, String price, String perItem, long bundleSize, boolean marked, List<String> facts) {
    private static final Pattern PRICE = Pattern.compile("Price: (.+) each");
    private static final Pattern AMOUNT = Pattern.compile("([1-9]\\d{0,17}) items?");
    private static final Pattern COUNT = Pattern.compile("\\d{1,18}");
    private static final String MARKER = "Per purchase: ";

    @Nullable
    static ShopTerms of(String lore) {
        List<String> lines = lore.lines().map(MenuPainter::clean).filter(line -> !line.isEmpty()).toList();
        // The item's own lore comes first and can contain the same lines.
        for (int i = lines.size() - 1; i >= 0; i--) {
            Matcher price = PRICE.matcher(lines.get(i));
            if (price.matches()) {
                return read(lines.subList(0, i), price.group(1), lines.subList(i + 1, lines.size()));
            }
        }
        return null;
    }

    @Nullable
    private static ShopTerms read(List<String> itemLore, String terms, List<String> facts) {
        String marker = fact(facts, MARKER);
        if (marker.isEmpty()) {
            return new ShopTerms(itemLore, terms, "", 1, false, facts);
        }
        Matcher amount = AMOUNT.matcher(marker);
        if (!amount.matches()) {
            return null;
        }
        long bundleSize = Long.parseLong(amount.group(1));
        if (bundleSize == 1) {
            return new ShopTerms(itemLore, terms, "", 1, true, facts);
        }
        String separator = " for " + bundleSize + " items, ";
        int split = terms.lastIndexOf(separator);
        return split <= 0 ? null : new ShopTerms(itemLore, terms.substring(0, split), terms.substring(split + separator.length()),
                bundleSize, true, facts);
    }

    String fact(String prefix) {
        return fact(facts, prefix);
    }

    String stock() {
        return fact("Stock: ");
    }

    boolean soldOut() {
        String stock = stock();
        return COUNT.matcher(stock).matches() && Long.parseLong(stock) < bundleSize;
    }

    private static String fact(List<String> facts, String prefix) {
        return facts.stream().filter(line -> line.startsWith(prefix)).findFirst()
                .map(line -> line.substring(prefix.length())).orElse("");
    }
}
