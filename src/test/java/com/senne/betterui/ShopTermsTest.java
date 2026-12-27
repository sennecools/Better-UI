package com.senne.betterui;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShopTermsTest {
    private static final String FAKE = "Price: 1 coin for 64 items, 0.02 coins each\nPer purchase: 64 items\nStock: 0\nBuys at: 900 coins\nFeatured\n";

    // The literal lines of SimpleEconomy's ListingText, in coins, dollars and a currency without decimals.
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Price: 20 coins for 16 items, 1.25 coins each         | 16  | 20 coins       | 1.25 coins",
            "Price: 10 coins for 3 items, about 3.33 coins each    | 3   | 10 coins       | about 3.33 coins",
            "Price: 0.01 coins for 64 items, under 0.01 coins each | 64  | 0.01 coins     | under 0.01 coins",
            "Price: 1,250 coins for 1250 items, 1 coin each        | 1250 | 1,250 coins   | 1 coin",
            "Price: $10.00 for 3 items, about $3.33 each           | 3   | $10.00         | about $3.33",
            "Price: $0.01 for 3 items, under $0.01 each            | 3   | $0.01          | under $0.01",
            "Price: $1,250.50 for 128 items, about $9.77 each      | 128 | $1,250.50      | about $9.77",
            "Price: 1 gem for 16 items, under 1 gem each           | 16  | 1 gem          | under 1 gem",
            "Price: 5 for 2 items, for 2 items, 2.50 each          | 2   | 5 for 2 items, | 2.50"
    })
    void readsAPurchaseOfSeveralItems(String line, long size, String price, String perItem) {
        ShopTerms terms = read(line + "\nPer purchase: " + size + " items\nStock: Unlimited\nShop: Ally's (Ally)\nClick to view");
        assertEquals(price, terms.price());
        assertEquals(perItem, terms.perItem());
        assertEquals(size, terms.bundleSize());
        assertTrue(terms.marked());
        assertFalse(terms.soldOut());
    }

    @ParameterizedTest
    @ValueSource(strings = {"20 coins", "1 coin", "$20", "$1,250.50", "0.01 coins", "3 gems"})
    void readsASingleItemFromNewAndOldServers(String price) {
        ShopTerms current = read("Price: " + price + " each\nPer purchase: 1 item\nStock: 28\nClick to view");
        ShopTerms old = read("Price: " + price + " each\nStock: 28\nClick to view");
        for (ShopTerms terms : List.of(current, old)) {
            assertEquals(price, terms.price());
            assertEquals("", terms.perItem());
            assertEquals(1, terms.bundleSize());
            assertEquals("28", terms.stock());
        }
        assertTrue(current.marked());
        assertFalse(old.marked(), "The icon count of an old server is stock");
    }

    @Test
    void ignoresTermsInTheItemsOwnLore() {
        ShopTerms bundle = read(FAKE + "Price: 20 coins for 16 items, 1.25 coins each\nPer purchase: 16 items\nStock: 28\nClick to view");
        assertEquals("20 coins", bundle.price());
        assertEquals("1.25 coins", bundle.perItem());
        assertEquals(16, bundle.bundleSize());

        ShopTerms single = read(FAKE + "Price: 20 coins each\nPer purchase: 1 item\nStock: 28\nClick to view");
        assertEquals("20 coins", single.price());
        assertEquals(1, single.bundleSize());
        assertTrue(single.marked());

        ShopTerms old = read(FAKE + "Price: 20 coins each\nStock: 28\nClick to view");
        assertEquals("20 coins", old.price());
        assertEquals(1, old.bundleSize());
        assertFalse(old.marked(), "The marker belongs to the item");

        for (ShopTerms terms : List.of(bundle, single, old)) {
            assertEquals("28", terms.stock());
            assertFalse(terms.soldOut());
            assertEquals("", terms.fact("Buys at: "));
            assertFalse(terms.facts().contains("Featured"));
            assertEquals(FAKE.lines().toList(), terms.itemLore());
        }
    }

    @Test
    void readsTheFactsBelowThePrice() {
        ShopTerms terms = read("§7A sharp blade\n\n§6Price: 20 coins for 16 items, 1.25 coins each\n§fPer purchase: 16 items\n§cStock: 12\n"
                + "Sold out: 12 left, a purchase needs 16\nBuys at: 1 coin per item\nShop: Price: 1 coin each (Ally)\nFeatured\nClick to view");
        assertEquals(List.of("A sharp blade"), terms.itemLore());
        assertEquals("20 coins", terms.price());
        assertEquals("12", terms.stock());
        assertEquals("1 coin per item", terms.fact("Buys at: "));
        assertEquals("Price: 1 coin each (Ally)", terms.fact("Shop: "));
        assertEquals("", terms.fact("Buying: "));
        assertTrue(terms.facts().contains("Featured"));
        assertEquals(List.of("Per purchase: 16 items", "Stock: 12", "Sold out: 12 left, a purchase needs 16", "Buys at: 1 coin per item",
                "Shop: Price: 1 coin each (Ally)", "Featured", "Click to view"), terms.facts());
    }

    @ParameterizedTest
    @CsvSource({"16, 0, true", "16, 12, true", "16, 15, true", "16, 16, false", "16, 17, false", "16, Unlimited, false",
            "1, 0, true", "1, 1, false", "1, Unlimited, false"})
    void aRestBelowOnePurchaseIsSoldOut(long size, String stock, boolean soldOut) {
        String terms = size == 1 ? "Price: $5 each\nPer purchase: 1 item" : "Price: $5 for 16 items, about $0.31 each\nPer purchase: 16 items";
        assertEquals(soldOut, read(terms + "\nStock: " + stock).soldOut());
        if (size == 1) {
            assertEquals(soldOut, read("Price: $5 each\nStock: " + stock).soldOut());
        }
    }

    @Test
    void aListingWithoutAStockLineIsNotSoldOut() {
        ShopTerms terms = read("Price: $5 each\nPer purchase: 1 item");
        assertEquals("", terms.stock());
        assertFalse(terms.soldOut());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "", "Click to view", "Stock: 28\nPer purchase: 16 items", "Price: 20 coins", "Unit price: 20 coins each", "Total: 20 coins",
            "Price: 20 coins each\nPer purchase: 16 items",
            "Price: 20 coins for 8 items, 2.50 coins each\nPer purchase: 16 items",
            "Price: 20 coins for 116 items, 0.17 coins each\nPer purchase: 16 items",
            "Price: 20 coins each\nPer purchase: 0 items",
            "Price: 20 coins each\nPer purchase: -1 items",
            "Price: 20 coins each\nPer purchase: many",
            "Price: 20 coins each\nPer purchase: 99999999999999999999 items"
    })
    void neverGuessesTermsItCannotRead(String lore) {
        assertNull(ShopTerms.of(lore));
    }

    private static ShopTerms read(String lore) {
        ShopTerms terms = ShopTerms.of(lore);
        assertNotNull(terms, lore);
        return terms;
    }
}
