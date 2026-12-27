package com.senne.betterui;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.Nullable;

/** One of the player's own listings. Stock and purchases are -1 when the server gives no number, such as "Unlimited". */
record ShopFacts(String name, ShopTerms terms, long stock, long purchases, long rest, String sold, boolean featured) {
    private static final Pattern NUMBER = Pattern.compile("\\d{1,18}");
    private static final int LOW_PURCHASES = 2;

    @Nullable
    static ShopFacts of(MenuEntry entry) {
        ShopTerms terms = ShopTerms.of(entry.lore());
        if (terms == null) {
            return null;
        }
        boolean counted = NUMBER.matcher(terms.stock()).matches();
        long stock = counted ? Long.parseLong(terms.stock()) : -1;
        long purchases = counted ? stock / terms.bundleSize() : -1;
        long rest = counted ? stock % terms.bundleSize() : 0;
        boolean featured = terms.facts().stream().anyMatch(fact -> fact.equals("Featured") || fact.startsWith("Featured until "));
        return new ShopFacts(MenuPainter.clean(entry.name()), terms, stock, purchases, rest, terms.fact("Sold: "), featured);
    }

    Level level() {
        if (purchases == 0) {
            return Level.OUT;
        }
        return purchases > 0 && purchases <= LOW_PURCHASES ? Level.LOW : Level.GOOD;
    }

    enum Level {
        OUT, LOW, GOOD
    }

    /** A price split for drawing the number large. The unit is empty when the currency sign is part of the amount. */
    record Money(String amount, String unit) {
        private static final Pattern WITH_UNIT = Pattern.compile("(\\d[\\d,]*(?:\\.\\d+)?) (.+)");

        static Money of(String price) {
            Matcher parts = WITH_UNIT.matcher(price);
            return parts.matches() ? new Money(parts.group(1), parts.group(2)) : new Money(price, "");
        }
    }
}
