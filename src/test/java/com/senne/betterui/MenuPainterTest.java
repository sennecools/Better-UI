package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.SheetGlyphInfo;
import com.senne.betterui.HubLayout.Rect;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class MenuPainterTest {
    private static final String UNKNOWN = "A rule this version does not know";
    private static final String REST = "Sold out: 12 left, a purchase needs 16";
    private static final String BUNDLE = "Price: 20 coins for 16 items, 1.25 coins each\nPer purchase: 16 items\n";

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    private static MenuEntry card(int slot, String name, String... lore) {
        return new MenuEntry(slot, name, String.join("\n", lore), MenuKind.Role.CARD);
    }

    private static MenuPainter.Badge badge(String... lore) {
        return MenuPainter.Badge.of(MenuPainter.Details.parse(String.join("\n", lore)));
    }

    private static MenuPainter.Tone tone(String line) {
        return MenuPainter.Details.parse(line).status().tone();
    }

    @Test
    void productsAndDestinationsKeepTheirPicture() {
        assertTrue(MenuPainter.showIcon(MenuKind.SHOP, card(0, "Arrow", "Price: $5 each", "Stock: 3", "Click to view")));
        assertTrue(MenuPainter.showIcon(MenuKind.SHOP, card(0, "Back", "Pays: $5 each", "Wanted: 3 of 9")));
        assertTrue(MenuPainter.showIcon(MenuKind.SHOP, card(4, "Paper", "Click another inventory item to change")));
        assertTrue(MenuPainter.showIcon(MenuKind.SHOP, card(0, "Tools & Co", "Owner: Alex", "Listings: 4")));
        assertTrue(MenuPainter.showIcon(MenuKind.ECONOMY, card(0, "Oak Door", "Quantity: 1", "Received: 2026-01-01 10:00 UTC")));
        assertTrue(MenuPainter.showIcon(MenuKind.ECONOMY, card(0, "Alex", "Stake: $50", "Creator picked: Heads")));
        assertTrue(MenuPainter.showIcon(MenuKind.RTP, card(0, "Cherry Grove", "Biome from minecraft", "Price: free")));
        assertTrue(MenuPainter.showIcon(MenuKind.LIMITS, card(0, "Hoppers", "You: 3/10", "Team: 5/20")));
        assertTrue(MenuPainter.showIcon(MenuKind.GENERIC, card(0, "Stone")));
    }

    @Test
    void stockIsNotShownAsTheItemCount() {
        assertTrue(MenuPainter.hidesCount(MenuKind.SHOP, card(0, "Arrow", "Price: $5 each", "Stock: 16", "Click to view"), 16));
        assertFalse(MenuPainter.hidesCount(MenuKind.SHOP, card(0, "Arrow", BUNDLE + "Stock: 64"), 16));
        assertFalse(MenuPainter.hidesCount(MenuKind.SHOP, card(0, "Arrow", "Pays: $5 each", "Wanted: 3 of 9"), 3));
        assertFalse(MenuPainter.hidesCount(MenuKind.ECONOMY, card(0, "Arrow", "Stock: 16"), 16));
        assertFalse(MenuPainter.hidesCount(MenuKind.GENERIC, card(0, "Arrow", "Stock: 16"), 16));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            Price: $5 each; Stock: 64; Buying: 16; Unit price: $5; Total: $80                 | 16 | true
            Price: $5 each; Stock: 64; Selling: 16; Unit price: $5; Total: $80                | 16 | true
            Price: $5 each; Stock: 500; Buying: 128; Unit price: $5; Total: $640              | 64 | false
            Price: $5 each; Stock: 64; Buying: 16; Unit price: $5; Total: $80                 | 64 | false
            Selling: 5; Unit price: $5; Tax: $1; You receive: $24; Buyer: Ally                | 5  | true
            Selling: 128; Unit price: $5; Tax: $1; You receive: $639; Buyer: Ally             | 64 | false
            Price: $5 for 16 items, $0.31 each; Per purchase: 16 items; Stock: 64; Buying: 16 items (1 purchase)  | 16 | true
            Price: $5 for 16 items, $0.31 each; Per purchase: 16 items; Stock: 64; Buying: 32 items (2 purchases) | 16 | false
            Buying: 16; Price: $5 each; Stock: 16; Click to view                              | 16 | false
            """)
    void aConfirmationOnlyCountsTheItemsThatChangeHands(String lore, int count, boolean shown) {
        Canvas canvas = draw(card(13, "Arrow", lore.split("; ")), new ItemStack(Items.ARROW, count), 140, 52, false);
        assertEquals(1, canvas.counts.size());
        assertEquals(shown, canvas.counts.getFirst() == null);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            Restock 64 items   | you have only 5            | You have only 5
            Restock all        | the listing is full        | The listing is full
            Withdraw 16 items  | only 3 in stock            | Only 3 in stock
            Quantity 64        | at most 10 items           | At most 10 items
            """)
    void anUnavailableCardSaysWhyAndNeverLooksActive(String name, String reason, String shown) {
        MenuEntry entry = card(12, name, "Unavailable: " + reason);
        for (int width : new int[]{88, 100, 140}) {
            for (int height : new int[]{36, 44, 52}) {
                Canvas canvas = draw(entry, new ItemStack(Items.GRAY_DYE), width, height, true);
                assertEquals(shown, canvas.words(UiPalette.MUTED), width + "x" + height);
                assertTrue(name.startsWith(canvas.words(UiPalette.DISABLED).replace("...", "")), canvas.texts.toString());
                assertEquals(List.of(new Fill(new Rect(10, 20, width, height), MenuPainter.alpha(UiPalette.RAISED, 0x80))), canvas.fills);
                assertEquals(canvas.texts, draw(entry, new ItemStack(Items.GRAY_DYE), width, height, false).texts);
            }
        }
        assertTrue(draw(card(12, name), new ItemStack(Items.LIME_DYE), 100, 44, true).paints(UiPalette.CYAN));
    }

    @Test
    void anUnavailableAmountShowsTheReasonBeforeItsTotal() {
        MenuEntry entry = card(10, "Buy 32 items", "Total: 40 coins", "Unavailable: only 28 in stock");
        Canvas canvas = draw(entry, new ItemStack(Items.GRAY_DYE), 140, 52, true);
        assertEquals(List.of("Buy 32 items", "Only 28 in stock", "40 coins"), canvas.values());
        assertFalse(canvas.paints(UiPalette.GOLD));
        assertEquals(List.of("Buy 32 items", "Only 28 in stock"), draw(entry, new ItemStack(Items.GRAY_DYE), 140, 22, true).values());
    }

    @Test
    void anUnavailableItemKeepsItsPictureWithoutLookingActive() {
        MenuEntry entry = card(13, "Arrow", BUNDLE + "Stock: 12\n" + REST, "Buying: 16 items (1 purchase)", "Total: 20 coins",
                "Unavailable: only 12 in stock", "Click to view");
        for (int height : new int[]{36, 52}) {
            Canvas canvas = draw(entry, new ItemStack(Items.ARROW, 16), 140, height, true);
            assertEquals(1, canvas.counts.size());
            assertTrue(canvas.values().contains("Only 12 in stock"), canvas.texts.toString());
            assertEquals("Sold out: 12 left", canvas.words(UiPalette.RED));
            assertFalse(canvas.paints(UiPalette.CYAN) || canvas.paints(UiPalette.HOVER), canvas.texts.toString());
        }
        MenuEntry cheap = card(13, "Arrow", "Price: $5 each", "Unavailable: the listing is full", "Click to view");
        assertFalse(draw(cheap, new ItemStack(Items.ARROW), 140, 52, true).paints(UiPalette.CYAN));
        assertTrue(draw(card(13, "Arrow", "Price: $5 each", "Click to view"), new ItemStack(Items.ARROW), 140, 52, true).paints(UiPalette.CYAN));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Sold: 4\nClick to manage", "Sold: 4\nFeatured until 2027-01-01 10:00 UTC", "Click to edit"})
    void aSoldOutListingIsRedButStillOpens(String facts) {
        for (String stock : List.of("Stock: 12\n" + REST, "Stock: 0")) {
            for (String name : List.of("Arrow", "Block of Raw Copper")) {
                MenuEntry entry = card(0, name, BUNDLE + stock, facts);
                for (int width = 88; width <= 140; width += 4) {
                    for (int height = 36; height <= 52; height++) {
                        Canvas canvas = draw(entry, new ItemStack(Items.ARROW, 16), width, height, true);
                        String size = name + " " + width + "x" + height + " " + canvas.texts;
                        assertTrue(List.of("Out of stock", "Sold out: 12 left", "Sold out").contains(canvas.words(UiPalette.RED)), size);
                        assertTrue(canvas.fills.contains(new Fill(new Rect(10, 20, 2, height), UiPalette.RED)), size);
                        assertTrue(canvas.fills.contains(new Fill(new Rect(10, 20, width, height), UiPalette.HOVER)), size);
                        assertTrue(canvas.paints(UiPalette.CYAN), size);
                        assertFalse(canvas.paints(UiPalette.GOLD), size);
                    }
                }
            }
        }
    }

    @Test
    void aSoldOutListingKeepsItsAction() {
        MenuEntry entry = card(0, "Arrow", "Price: $5 each", "Per purchase: 1 item", "Stock: 0", "Sold: 4", "Click to manage");
        assertEquals("Manage", draw(entry, new ItemStack(Items.ARROW), 140, 52, true).words(UiPalette.CYAN));
        MenuEntry stocked = card(0, "Arrow", BUNDLE + "Stock: 16", "Sold: 4", "Click to manage");
        assertFalse(draw(stocked, new ItemStack(Items.ARROW, 16), 140, 52, false).paints(UiPalette.RED));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            88  | 36 | Items per purchase: 16
            88  | 36 | Items per purchase: 1000000
            119 | 52 | Items per purchase: 16
            140 | 52 | Items per purchase: 2304
            88  | 52 | Price per purchase: 1,250.50 coins
            100 | 44 | Put in stock: 2304 items
            """)
    void aShopButtonKeepsTheWordsBesideItsNumber(int width, int height, String name) {
        Canvas canvas = draw(card(18, name, "Now: 20 coins for 16 items"), new ItemStack(Items.HOPPER), width, height, false);
        assertEquals(name, canvas.words(UiPalette.TEXT));
        assertTrue(List.of("", "20 coins for 16 items", "20 coins for 16", "20 coins / 16x").contains(canvas.words(UiPalette.GOLD)),
                canvas.texts.toString());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            140 | 52 | 20 coins for 16 items | Per purchase: 16
            128 | 52 | 20 coins for 16       | Per purchase: 16
            119 | 52 | 20 coins for 16       | Per purchase: 16
            100 | 52 | 20 coins for 16       | 16 per sale
            96  | 52 | 20 coins / 16x        | 16 per sale
            88  | 52 | 20 / 16x              | 16 per sale
            """)
    void aListingCardShowsTheWholeOffer(int width, int height, String offer, String amount) {
        Canvas canvas = draw(card(0, "Steak", BUNDLE + "Stock: 64", "Sold: 0", "Click to manage"), new ItemStack(Items.COOKED_BEEF, 16),
                width, height, false);
        assertEquals(offer, canvas.words(UiPalette.GOLD));
        assertTrue(canvas.values().contains(amount), canvas.texts.toString());
        assertTrue(canvas.values().contains(width == 88 ? "64 left" : "Stock: 64"), canvas.texts.toString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"20 coins for 16 items, 1.25 coins each", "1,234,567.89 coins for 2304 items, about 535.84 coins each",
            "$80 for 128 items, under $0.01 each", "1,234,567.89 coins each"})
    void noShopCardCutsANumber(String price) {
        List<String> numbers = List.of(price.replaceAll("[^\\d.,$ ]", "").strip().split("[ ]+|, "));
        for (int width = 88; width <= 140; width++) {
            for (int height = 36; height <= 52; height++) {
                Canvas listing = draw(card(0, "Steak", "Price: " + price, "Per purchase: 128 items", "Stock: 6400"),
                        new ItemStack(Items.COOKED_BEEF), width, height, false);
                Canvas button = draw(card(16, "Change price", "Now: " + price), new ItemStack(Items.SUNFLOWER), width, height, false);
                for (Canvas canvas : List.of(listing, button)) {
                    String shown = canvas.words(UiPalette.GOLD);
                    // Beside the picture of the lowest cards a price of a million has no room at all.
                    boolean tooWide = canvas == listing && height < 40 && width < 107 && price.startsWith("1,234,567.89");
                    assertEquals(tooWide, shown.equals("..."), width + "x" + height + " " + canvas.texts);
                    assertTrue(tooWide || !shown.isEmpty() && !shown.contains("..."), width + "x" + height + " " + canvas.texts);
                    assertFalse(canvas.values().contains("Stock:"), width + "x" + height + " " + canvas.texts);
                    for (String word : shown.replace("...", "").split(" ")) {
                        String number = word.replaceAll("[^\\d.,$]", "").replaceAll(",$", "");
                        assertTrue(number.isEmpty() || numbers.contains(number), width + "x" + height + " " + canvas.texts);
                    }
                }
            }
        }
    }

    @Test
    void onlyShopCardsCutBetweenWords() {
        MenuEntry entry = card(0, "Notice", "Until 2027-01-01 10:00 UTC");
        assertTrue(draw(entry, new ItemStack(Items.NETHER_STAR), 119, 44, false).values().contains("Until..."));
        assertTrue(draw(MenuKind.GENERIC, entry, new ItemStack(Items.NETHER_STAR), 119, 36, false).values().stream()
                .anyMatch(text -> text.matches("Until \\d.*\\.\\.\\.")));
    }

    @Test
    void statusesGetShorterInsteadOfCutOff() {
        assertEquals(List.of(REST, "Sold out: 12 left", "Sold out"), MenuPainter.statusLabels(REST));
        assertEquals(List.of("Out of stock", "Sold out"), MenuPainter.statusLabels("Out of stock"));
        assertEquals(List.of("Closed"), MenuPainter.statusLabels("Closed"));
    }

    @Test
    void actionsAreTextOnly() {
        assertFalse(MenuPainter.showIcon(MenuKind.SHOP, card(10, "Buy 16", "Total: $80")));
        assertFalse(MenuPainter.showIcon(MenuKind.SHOP, card(24, "Feature listing", "Price: $500", "Lasts 1d")));
        assertFalse(MenuPainter.showIcon(MenuKind.SHOP, card(0, "Unknown item: x", "Price: $5 each")));
        assertFalse(MenuPainter.showIcon(MenuKind.ECONOMY, card(10, "Side: Heads", "Click to switch")));
        assertFalse(MenuPainter.showIcon(MenuKind.RTP, card(40, "Search")));
        assertFalse(MenuPainter.showIcon(MenuKind.LIMITS, card(22, "No blocks placed")));
        assertFalse(MenuPainter.showIcon(MenuKind.LEVELING, card(9, "Star Trail", "Price: $5", "Click to buy")));
        assertFalse(MenuPainter.showIcon(MenuKind.DAILY, card(9, "Day 1", "Reward: $5", "Claimed")));
        assertFalse(MenuPainter.showIcon(MenuKind.GENERIC, card(0, "Next page")));
        for (MenuKind.Role role : List.of(MenuKind.Role.CONTROL, MenuKind.Role.SIDEBAR, MenuKind.Role.HIDDEN)) {
            assertFalse(MenuPainter.showIcon(MenuKind.GENERIC, new MenuEntry(0, "Stone", "", role)));
        }
    }

    @Test
    void onlyTheTodaySummaryIsLeftToTheHeader() {
        assertTrue(MenuPainter.isTodayHeader(card(10, "Daily claim")));
        assertTrue(MenuPainter.isTodayHeader(card(12, "Remaining daily XP")));
        assertTrue(MenuPainter.isTodayHeader(card(14, "Remaining XP")));
        assertTrue(MenuPainter.isTodayHeader(card(16, "Daily challenges")));
        assertFalse(MenuPainter.isTodayHeader(card(16, "Mine 64 stone")));
        assertFalse(MenuPainter.isTodayHeader(card(4, "Daily Challenges")));
    }

    @Test
    void challengeHeaderCountsRerolls() {
        MenuPainter.ChallengeHeader header = MenuPainter.ChallengeHeader.of(MenuPainter.Details.parse(
                "Completed: 0 / 6\nBonus: open\nFree rerolls left: 1 / 1\nPaid rerolls left: 1 / 2"));
        assertEquals("Daily Challenges (0/6)", header.title());
        assertEquals("Rerolls: 1 Free · 1 Paid", header.rerolls().getFirst());

        MenuPainter.ChallengeHeader loading = MenuPainter.ChallengeHeader.of(MenuPainter.Details.parse("Challenges are loading"));
        assertEquals("Daily Challenges", loading.title());
        assertEquals(List.of("Challenges are loading"), loading.rerolls());
    }

    @Test
    void badgesShowHowToGetACosmetic() {
        assertEquals(new MenuPainter.Badge("Equipped", MenuPainter.Tone.ACTIVE, false, "Unequip"), badge("Equipped - click to unequip"));
        assertEquals(new MenuPainter.Badge("Owned", MenuPainter.Tone.IDLE, false, "Equip"), badge("Owned - click to equip"));
        assertEquals(new MenuPainter.Badge("$50", MenuPainter.Tone.PRICE, false, "Buy"), badge("Price: $50", "Click to buy"));
        assertEquals("Confirm", badge("Price: $50", "Click again to confirm").trailing());
        assertEquals(new MenuPainter.Badge("Level 12", MenuPainter.Tone.BAD, true, "$50"), badge("Price: $50", "Requires level 12"));
        assertEquals(new MenuPainter.Badge("Level 9", MenuPainter.Tone.PLAIN, true, ""), badge("Unlocked by reaching level 9"));
        assertTrue(badge("Not for sale").locked());
        assertEquals(new MenuPainter.Badge("Free", MenuPainter.Tone.PLAIN, false, "Reroll"), badge("Cost: free (daily free reroll)", "Click to reroll"));
        assertNull(badge("3 / 10", "Reward: 50 XP", "Click to open daily challenges"));
    }

    @Test
    void onlyCoinAmountsAreGold() {
        for (MenuPainter.Tone tone : MenuPainter.Tone.values()) {
            assertEquals(tone == MenuPainter.Tone.PRICE, tone.color == UiPalette.GOLD, tone.name());
        }
        assertEquals(List.of(new MenuPainter.Part("$5 each", UiPalette.GOLD)), MenuPainter.priceParts("$5 each"));
        assertEquals(List.of(new MenuPainter.Part("Free", UiPalette.TEXT)), MenuPainter.priceParts("Free"));
        assertEquals(List.of(new MenuPainter.Part("50 XP", UiPalette.TEXT)), MenuPainter.priceParts("50 XP"));
        assertEquals(List.of(new MenuPainter.Part("50 XP + ", UiPalette.TEXT), new MenuPainter.Part("$10", UiPalette.GOLD)),
                MenuPainter.priceParts("50 XP + $10"));
    }

    @Test
    void statusesHaveTheirOwnTone() {
        assertEquals(MenuPainter.Tone.ACTIVE, tone("Tracked"));
        assertEquals(MenuPainter.Tone.GOOD, tone("Completed"));
        assertEquals(MenuPainter.Tone.BAD, tone("Stock: 0"));
        assertEquals(MenuPainter.Tone.BAD, tone(REST));
        for (String neutral : List.of("Not claimed yet", "Ready in 4m 10s", "Expires in 2d", "Tomorrow", "Upcoming", "Featured", "Featured until 10:00")) {
            assertEquals(MenuPainter.Tone.IDLE, tone(neutral), neutral);
        }
    }

    @Test
    void gaugesAreCyanUntilTheyAreFull() {
        for (MenuKind kind : MenuKind.values()) {
            assertEquals(UiPalette.CYAN, MenuPainter.gaugeColor(kind, 0), kind.name());
            assertEquals(UiPalette.CYAN, MenuPainter.gaugeColor(kind, 0.99), kind.name());
            assertEquals(kind == MenuKind.LIMITS ? UiPalette.RED : UiPalette.GREEN, MenuPainter.gaugeColor(kind, 1), kind.name());
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            0 / 2500  | Medium
            0/2500    | Hard
            0 / 2,500 | Expert
            0/2,500   | Hard
            """)
    void challengesKeepTheirProgressRewardsTierAndUnknownLore(String progress, String tier) {
        MenuPainter.Details details = MenuPainter.Details.parse(String.join("\n", progress, ".......... 0%",
                "Reward: 1,250 XP", "Reward: $7,500.00", UNKNOWN, "Click to track", "Tier: " + tier));
        assertEquals(List.of(new MenuPainter.Gauge("Progress", progress.replace(" ", ""), 0, 2500)), details.gauges());
        assertEquals("1,250 XP + $7,500.00", details.price());
        assertEquals("Track", details.action());
        assertEquals(tier, details.value("Tier: "));
        assertEquals(List.of(UNKNOWN, "Tier: " + tier), details.notes());
        assertNull(details.status());
    }

    @Test
    void groupedAmountsLeaveOtherLoreAlone() {
        assertEquals(List.of(new MenuPainter.Gauge("You", "3/10", 3, 10)), MenuPainter.Details.parse("You: 3/10").gauges());
        assertEquals(List.of(new MenuPainter.Gauge("XP to level 5", "1,250/2,500", 1250, 2500)),
                MenuPainter.Details.parse("1,250 / 2,500 XP to level 5").gauges());
        for (String note : List.of("100 / 64 / -2500", "100 / 64 / 2,500", "100 / 2,500 / 64", "12,5 / 100", "Rerolls: 1 / 2,500")) {
            MenuPainter.Details details = MenuPainter.Details.parse(note);
            assertEquals(List.of(), details.gauges(), note);
            assertEquals(List.of(note), details.notes());
        }
        assertEquals("$1,250 each", MenuPainter.Details.parse("Price: $1,250 each").price());
    }

    @Test
    void theChallengeCardAddsTheTierOnlyWhereItFits() {
        assertEquals(List.of("1,250/2,500", "Mine stone", "1,250 XP + ", "$7,500.00", " · Hard"),
                drawChallenge(200, "Mine stone", "Click to track").values());
        assertEquals(List.of("1,250/2,500", "Mine stone", "Tracked", "1,250 XP + ", "$7,500.00"),
                drawChallenge(200, "Mine stone", "Tracked - click to stop").values());
    }

    @ParameterizedTest
    @ValueSource(ints = {100, 140, 200})
    void aLongChallengeStaysInsideItsCard(int width) {
        Canvas canvas = drawChallenge(width, "Mine 2,500 blocks of deepslate", "Tracked - click to stop");
        assertEquals(width < 200 ? "50%" : "1,250/2,500", canvas.values().getFirst());
        Rect card = new Rect(10, 20, width, 44);
        for (Rect drawn : canvas.drawn) {
            assertEquals(drawn, drawn.width() == 0 || drawn.height() == 0 ? drawn : drawn.intersect(card));
        }
    }

    @Test
    void shopTogglesHaveAShortName() {
        assertEquals(List.of("Favorites only", "Favorites"), MenuPainter.toggleLabels("Favorites only"));
        assertEquals(List.of("Featured only", "Featured"), MenuPainter.toggleLabels("Featured only"));
        assertEquals(List.of("Own trail"), MenuPainter.toggleLabels("Own trail"));
    }

    @Test
    void buttonsAreWords() {
        assertEquals("← Back", MenuLabels.button("Back", List.of()).getFirst());
        assertEquals("‹ Prev", MenuLabels.button("Previous page", List.of("Page 1 / 3")).getFirst());
        assertEquals("Next ›", MenuLabels.button("Next page", List.of("Page 3 / 3")).getFirst());
        assertEquals("✕ Close", MenuLabels.button("Close", List.of()).getFirst());
        assertEquals("Page 2 / 5", MenuLabels.button("Page 2 of 5", List.of()).getFirst());
        assertEquals("Page 2 / 5", MenuLabels.button("Block limits", List.of("Page 2 of 5")).getFirst());
        assertEquals(List.of("Sort: Newest", "Newest"), MenuLabels.button("Sort: Newest", List.of()));
        assertEquals(new MenuLabels.Toggle("Own trail", true), MenuLabels.Toggle.parse("Own trail: on"));
        assertNull(MenuLabels.Toggle.parse("Mod: All"));
    }

    private static Canvas drawChallenge(int width, String name, String action) {
        return draw(MenuKind.LEVELING,
                card(21, name, "1,250 / 2,500", "|||||..... 50%", "Reward: 1,250 XP", "Reward: $7,500.00", UNKNOWN, action, "Tier: Hard"),
                ItemStack.EMPTY, width, 44, false);
    }

    private static Canvas draw(MenuEntry entry, ItemStack stack, int width, int height, boolean hovered) {
        return draw(MenuKind.SHOP, entry, stack, width, height, hovered);
    }

    private static Canvas draw(MenuKind kind, MenuEntry entry, ItemStack stack, int width, int height, boolean hovered) {
        Canvas canvas = new Canvas();
        FontSet glyphs = new Glyphs();
        MenuPainter.draw(canvas, new Font(location -> glyphs, false), kind, entry,
                new MenuLayout.Cell(entry.slot(), 10, 20, width, height), stack, hovered);
        return canvas;
    }

    private record Glyph() implements GlyphInfo {
        @Override
        public float getAdvance() {
            return 6;
        }

        @Override
        public BakedGlyph bake(Function<SheetGlyphInfo, BakedGlyph> stitcher) {
            throw new UnsupportedOperationException();
        }
    }

    private static final class Glyphs extends FontSet {
        private Glyphs() {
            super(null, ResourceLocation.withDefaultNamespace("default"));
        }

        @Override
        public GlyphInfo getGlyphInfo(int character, boolean filterFishyGlyphs) {
            return new Glyph();
        }
    }

    private record Text(String value, int color) {
    }

    private record Fill(Rect area, int color) {
    }

    private static final class Canvas extends GuiGraphics {
        private final List<Rect> drawn = new ArrayList<>();
        private final List<Text> texts = new ArrayList<>();
        private final List<Fill> fills = new ArrayList<>();
        private final List<String> counts = new ArrayList<>();

        private Canvas() {
            super(Minecraft.getInstance(), null);
        }

        private List<String> values() {
            return texts.stream().map(Text::value).toList();
        }

        private String words(int color) {
            return texts.stream().filter(text -> text.color() == color).map(Text::value).collect(Collectors.joining(" "));
        }

        private boolean paints(int color) {
            return !words(color).isEmpty() || fills.stream().anyMatch(fill -> fill.color() == color);
        }

        @Override
        public void fill(int minX, int minY, int maxX, int maxY, int color) {
            Rect area = new Rect(minX, minY, maxX - minX, maxY - minY);
            drawn.add(area);
            fills.add(new Fill(area, color));
        }

        @Override
        public int drawString(Font font, String text, int x, int y, int color, boolean shadow) {
            drawn.add(new Rect(x, y, font.width(text), 8));
            texts.add(new Text(text, color));
            return 0;
        }

        @Override
        public void renderItem(ItemStack stack, int x, int y) {
        }

        @Override
        public void renderItemDecorations(Font font, ItemStack stack, int x, int y, String text) {
            counts.add(text);
        }
    }
}
