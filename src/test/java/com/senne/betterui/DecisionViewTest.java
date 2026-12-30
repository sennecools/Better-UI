package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.SheetGlyphInfo;
import com.senne.betterui.DecisionView.Kind;
import com.senne.betterui.DecisionView.Purse;
import com.senne.betterui.DecisionView.Question;
import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class DecisionViewTest {
    private static final Rect LARGE = new Rect(150, 95, 660, 350);
    private static final Rect SMALL = new Rect(38, 60, 244, 150);
    private static final String LISTING = "Price: 320 coins for 16 items, 20 coins each\nPer purchase: 16 items\nStock: 128\nSold: 48\n";
    private static final String INBOX = "Remaining stock goes to /inbox";
    private static final String OWN = LISTING + INBOX;
    private static final String FEATURE = LISTING + "Feature for 24h 0m\nCost: 500 coins\nBalance: 2,500 coins";
    private static final String PLACE = "Price: 1,000 coins\nBalance: 2,500 coins";
    private static final String ORDER = "Pays: 6 coins each\nWanted: 24 of 64\nBuyer: Alex\nClick to cancel your order";
    private static final String GAME = "wants to play Connect four for 100 coins.\nBalance: 2,500 coins";
    private static final String LONG_NAME = "Enchanted Netherite Chestplate of the Ancient City and the Deep Dark";

    private final DecisionView view = new DecisionView();

    private record Case(String title, String name, String lore) {
    }

    private static final List<Case> CASES = List.of(
            new Case(DecisionView.REMOVE, "Diamond", OWN),
            new Case(DecisionView.REMOVE, "Diamond", OWN.replace("Stock: 128", "Stock: 0")),
            new Case(DecisionView.REMOVE, "Remove Iron Ingot", ""),
            new Case(DecisionView.REMOVE, "Diamond", LISTING),
            new Case(DecisionView.REMOVE, "Diamond", ""),
            new Case(DecisionView.FEATURE, "Diamond", FEATURE),
            new Case(DecisionView.FEATURE, "Diamond", FEATURE.replace("2,500", "100")),
            new Case(DecisionView.FEATURE, "Diamond", FEATURE.replace("320 coins", "1,234,567.89 coins")
                    .replace("Cost: 500 coins", "Cost: 1,234,567.89 coins").replace("24h 0m", "36h 30m")),
            new Case(DecisionView.SLOT, "Extra shop slot", PLACE),
            new Case(DecisionView.SLOT, "Extra shop slot", PLACE.replace("1,000 coins", "$1,234,567.89").replace("2,500 coins", "$9,234,567.89")),
            new Case(DecisionView.CANCEL_ORDER, "Blaze Rod", ORDER),
            new Case(DecisionView.CANCEL_ORDER, "Blaze Rod", ORDER.replace("24 of 64", "999999 of 1000000")),
            new Case(DecisionView.REQUEST, "Alex", GAME),
            new Case(DecisionView.REQUEST, "Alex", GAME.replace("100 coins", "1,234,567.89 coins")));

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @Test
    void ownListingGoesFromTheShopToTheInbox() {
        ViewCanvas canvas = show(LARGE, DecisionView.REMOVE, "Diamond", OWN);
        assertShows(canvas, "Remove listing?", "Your shop", "Diamond x16 for 320 coins", "No longer for sale", "In stock now", "x128",
                "Your inbox", "Claim them there", "You keep everything that is not sold", "Remove listing", "Cancel");
        assertEquals(List.of(Items.BARREL, Items.ENDER_CHEST, Items.DIAMOND), canvas.stacks.stream().map(stack -> stack.stack().getItem()).toList());
        assertEquals(UiPalette.RED, canvas.color("Remove listing"));
    }

    @Test
    void ownListingWithoutStockPromisesNothing() {
        ViewCanvas canvas = show(LARGE, DecisionView.REMOVE, "Diamond", OWN.replace("Stock: 128", "Stock: 0"));
        assertShows(canvas, "No stock left", "Nothing to claim");
        assertHides(canvas, "You get back", "x0", "Claim them there", "You keep everything that is not sold");
    }

    @Test
    void adminListingWarnsThatItsStockIsGone() {
        ViewCanvas canvas = show(LARGE, DecisionView.REMOVE, "Remove Iron Ingot", "");
        assertShows(canvas, "Iron Ingot", "from the admin shop", "Remaining stock", "is cleared", "You do not get it back",
                "Nothing goes to an inbox",
                "Players can no longer trade it here", "If the listing changes first, nothing is removed");
        assertHides(canvas, "Your inbox", "You get back", "Your shop");
        assertEquals(UiPalette.ORANGE, canvas.color("is cleared"));
    }

    @ParameterizedTest
    @ValueSource(strings = {LISTING, "", LISTING + INBOX + "\nSome other line", "Price: 5 coins each\nStock: 3"})
    void withoutProofOfTheOwnerNothingIsPromised(String lore) {
        for (Rect area : List.of(LARGE, SMALL)) {
            String text = show(area, DecisionView.REMOVE, "Diamond", lore).joined();
            for (String claim : List.of("You get back", "Your inbox", "Claim", "is cleared", "admin", "Your shop", "You keep")) {
                assertFalse(text.contains(claim), claim + " in: " + text);
            }
        }
        assertEquals(Kind.LISTING, question(DecisionView.REMOVE, "Diamond", lore).kind());
        assertShows(show(LARGE, DecisionView.REMOVE, "Diamond", lore), "Not known where it goes", "Check the stock before you remove it");
        assertTrue(show(SMALL, DecisionView.REMOVE, "Diamond", lore).joined().contains("The server does not say"));
    }

    @Test
    void itemLoreOrNameCannotFakeTheOwner() {
        assertEquals(Kind.LISTING, question(DecisionView.REMOVE, "Diamond", INBOX + "\n" + LISTING).kind());
        assertEquals(Kind.LISTING, question(DecisionView.REMOVE, "Diamond", INBOX).kind(), "the server always sends the price with it");
        assertEquals(Kind.OWN_LISTING, question(DecisionView.REMOVE, "Remove Iron Ingot", OWN).kind());
        assertEquals(Kind.LISTING, question(DecisionView.REMOVE, "Remove Iron Ingot", LISTING).kind());
    }

    @Test
    void featureShowsPriceTimeBalanceAndTheListing() {
        ViewCanvas canvas = show(LARGE, DecisionView.FEATURE, "Diamond", FEATURE);
        assertShows(canvas, "Feature listing?", "You", "Your coins", "2,500 coins", "2,000 coins", "You pay", "500 coins", "On top for", "24 hours",
                "Featured",
                "Diamond", "x16 for 320 coins", "128 in stock", "Featured items come first under Newest", "Feature for 500 coins");
        assertEquals(UiPalette.BACKDROP, canvas.color("Feature for 500 coins"));
        assertEquals(3, canvas.text("500 coins").scale());
        assertEquals(UiPalette.MUTED, canvas.color("Your coins"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"660 | 350 | 2,500 coins | 2,000 coins", "551 | 271 | 2,500 | 2,000 coins", "364 | 172 | 2,500 | 2,000"})
    void balanceGivesUpItsFirstCurrencyFirst(int width, int height, String now, String after) {
        ViewCanvas canvas = show(new Rect(37, 21, width, height), DecisionView.FEATURE, "Diamond", FEATURE);
        assertShows(canvas, now, after, "500 coins");
        assertEquals(UiPalette.MUTED, canvas.color(now));
        assertEquals(UiPalette.GOLD, canvas.color(after));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"2 coins | 3 coins | 1 coin", "1 coin | 3 coins | 2 coins", "2 gems | 5 gems | 3 gems", "2 gems | 3 gems | 1"})
    void whatIsLeftHasTheRightCurrency(String cost, String balance, String after) {
        ViewCanvas canvas = show(LARGE, DecisionView.SLOT, "Extra shop slot", "Price: " + cost + "\nBalance: " + balance);
        assertShows(canvas, cost, balance, after);
        assertHides(canvas, "1 coins", "1 gems");
    }

    @Test
    void sentencesToReadAreNotGrey() {
        assertEquals(UiPalette.TEXT, show(LARGE, DecisionView.FEATURE, "Diamond", FEATURE).color("Featured items come first under Newest"));
        assertEquals(UiPalette.TEXT, show(LARGE, DecisionView.REMOVE, "Remove Iron Ingot", "").color("You do not get it back"));
        assertEquals(UiPalette.TEXT, show(LARGE, DecisionView.CANCEL_ORDER, "Blaze Rod", ORDER).color("Unused coins go back"));
    }

    @Test
    void newPlaceShowsPriceAndBalance() {
        assertShows(show(LARGE, DecisionView.SLOT, "Extra shop slot", PLACE), "Buy one more place?", "You pay", "1,000 coins", "2,500 coins", "1,500 coins", "New place",
                "Room for 1 more listing", "You pay once and keep the place", "Buy for 1,000 coins");
    }

    @Test
    void missingCoinsAreToldButTheServerDecides() {
        ViewCanvas canvas = show(LARGE, DecisionView.SLOT, "Extra shop slot", PLACE.replace("2,500", "999"));
        assertEquals(UiPalette.RED, canvas.color("You do not have enough coins"));
        assertEquals(UiPalette.RED, canvas.color("999 coins"));
        assertEquals(11, view.press(11, 0, false));
        ViewCanvas small = show(SMALL, DecisionView.SLOT, "Extra shop slot", PLACE.replace("2,500", "999"));
        assertTrue(small.joined().contains("Not enough, you have 999 coins"), small.joined());
    }

    @Test
    void aPriceThatDoesNotFitCannotBePaid() {
        String most = "9,223,372,036,854,775,807 coins";
        show(LARGE, DecisionView.SLOT, "Extra shop slot", PLACE.replace("1,000 coins", most));
        assertEquals(11, view.press(11, 0, false));
        ViewCanvas canvas = show(new Rect(37, 21, 325, 150), DecisionView.SLOT, "Extra shop slot", PLACE.replace("1,000 coins", most));
        assertFalse(canvas.joined().contains("9,223"), canvas.joined());
        assertEquals(List.of(-1, 15), Stream.of(11, 15).map(slot -> view.press(slot, 0, false)).toList());
        assertEquals(List.of("Buy for " + most, DecisionView.HIDDEN), view.describe(11, slot -> ItemStack.EMPTY));
    }

    @Test
    void cancelledOrderShowsItsProgressAndNoRefundAmount() {
        ViewCanvas canvas = show(LARGE, DecisionView.CANCEL_ORDER, "Blaze Rod", ORDER);
        assertShows(canvas, "Cancel your buy order?", "Blaze Rod", "6 coins each", "Got 40 of 64", "No longer wanted", "x24", "Unused coins go back", "You",
                "Buyer", "Cancel order", "Keep order");
        for (Rect area : List.of(LARGE, SMALL)) {
            assertFalse(show(area, DecisionView.CANCEL_ORDER, "Blaze Rod", ORDER).joined().contains("144"), "the server sends no refund");
        }
        assertFalse(view.describe(13, slot -> ItemStack.EMPTY).toString().contains("144"));
    }

    @Test
    void itemLoreCannotFakeAmounts() {
        String fake = "Pays: 1 coin each\nWanted: 1 of 2\nFeature for 1h 0m\nCost: 1 coin\nBalance: 9 coins\nPrice: 1 coin each\nStock: 5\n";
        assertShows(show(LARGE, DecisionView.FEATURE, "Diamond", fake + FEATURE), "500 coins", "24 hours", "2,000 coins", "128 in stock");
        assertShows(show(LARGE, DecisionView.CANCEL_ORDER, "Blaze Rod", fake + ORDER), "6 coins each", "Got 40 of 64");
    }

    @Test
    void incompleteQuestionsAreLeftToTheOrdinaryLayout() {
        assertFalse(supports(DecisionView.FEATURE, LISTING));
        assertFalse(supports(DecisionView.FEATURE, FEATURE.replace("Cost: ", "Fee: ")));
        assertFalse(supports(DecisionView.FEATURE, "Feature for 24h 0m\nCost: 500 coins\nBalance: 2,500 coins"));
        assertFalse(supports(DecisionView.SLOT, "Price: 1,000 coins"));
        assertFalse(supports(DecisionView.CANCEL_ORDER, ORDER.replace("24 of 64", "some")));
        assertFalse(supports(DecisionView.CANCEL_ORDER, ORDER.replace("24 of 64", "65 of 64")));
        assertFalse(supports(DecisionView.CANCEL_ORDER, ORDER.replace("cancel your", "sell to this")));
        for (String title : List.of("Confirm purchase", "Remove listing", "", "Accept Coinflip?")) {
            assertFalse(supports(title, OWN), title);
        }
    }

    @Test
    void unknownButtonsAreLeftToTheOrdinaryLayout() {
        MenuEntry item = entry(13, "Diamond", OWN);
        for (List<MenuEntry> entries : List.of(List.<MenuEntry>of(), List.of(item), List.of(entry(11, "Confirm", ""), item),
                List.of(entry(11, "Shift-click", "Shift-click to do something"), item, entry(15, "Cancel", "")),
                List.of(entry(11, "Confirm", ""), entry(15, "Cancel", "")))) {
            assertFalse(view.supports(DecisionView.REMOVE, entries), entries.toString());
            assertEquals(List.of(), view.arrange(LARGE, entries, "", 0).cells());
            assertEquals(-1, view.press(11, 0, false));
            assertEquals(-1, view.press(15, 0, false));
            assertEquals(List.of(), view.describe(13, slot -> ItemStack.EMPTY));
            assertDoesNotThrow(() -> draw(ViewCanvas.FONT, -1));
        }
    }

    @Test
    void onlyAPlainClickOnAButtonIsForwarded() {
        for (Case shown : CASES) {
            show(LARGE, shown.title(), shown.name(), shown.lore());
            assertEquals(List.of(11, 15), Stream.of(11, 15).map(slot -> view.press(slot, 0, false)).toList());
            for (int slot : List.of(11, 15)) {
                assertEquals(-1, view.press(slot, 0, true), "the host clears shift only for a marked button");
            }
            for (int slot : List.of(13, 12, 0, -1, MenuView.FIRST_VIRTUAL)) {
                assertEquals(-1, view.press(slot, 0, false));
            }
        }
    }

    @Test
    void processingCanBeNeitherConfirmedNorCancelled() {
        for (Case shown : CASES) {
            List<MenuEntry> entries = List.of(entry(11, "Processing...", ""), entry(13, shown.name(), shown.lore()), entry(15, "Cancel", ""));
            assertTrue(view.supports(shown.title(), entries));
            view.arrange(LARGE, entries, "", 0);
            ViewCanvas canvas = draw(ViewCanvas.FONT, -1);
            String cancel = shown.title().equals(DecisionView.CANCEL_ORDER) ? "Keep order" : "Cancel";
            assertEquals(UiPalette.DISABLED, canvas.color("Processing..."));
            assertEquals(UiPalette.DISABLED, canvas.color(cancel));
            for (int slot : List.of(11, 15)) {
                assertEquals(canvas.fills, draw(ViewCanvas.FONT, slot).fills, "a button that does nothing does not light up");
                for (int button : List.of(0, 1)) {
                    assertEquals(-1, view.press(slot, button, false));
                    assertEquals(-1, view.press(slot, button, true));
                }
            }
            assertEquals(List.of("Processing..."), view.describe(11, slot -> ItemStack.EMPTY));
            assertEquals(List.of(cancel, "Not possible while processing"), view.describe(15, slot -> ItemStack.EMPTY));

            show(LARGE, shown.title(), shown.name(), shown.lore());
            assertEquals(List.of(11, 15), Stream.of(11, 15).map(slot -> view.press(slot, 0, false)).toList(), "a refusal gives both back");
        }
    }

    @ParameterizedTest(name = "{0}x{1}: {2}")
    @CsvSource(delimiter = '|', value = {
            "364 | 172 | 1,250 coins     | 16 for 1,250", "325 | 150 | 1,250 coins     | 16 for 1,250",
            "364 | 172 | 1,234,567.89 coins | 16 for 1,234,567.89", "325 | 150 | 1,234,567.89 coins | 16 for 1,234,567.89",
            "364 | 172 | $1,250.00       | x16 for $1,250.00"
    })
    void bundlePriceAlwaysHasItsSize(int width, int height, String price, String shown) {
        Rect area = new Rect(37, 21, width, height);
        String listing = LISTING.replace("320 coins", price);
        for (Case bundle : List.of(new Case(DecisionView.REMOVE, "Diamond", listing + INBOX), new Case(DecisionView.REMOVE, "Diamond", listing),
                new Case(DecisionView.FEATURE, "Diamond", FEATURE.replace("320 coins", price)))) {
            ViewCanvas canvas = show(area, bundle.title(), bundle.name(), bundle.lore());
            boolean fits = 6 * ("16 for " + price.replace(" coins", "")).length() <= width * 285 / 1000 - 8;
            assertEquals(fits, canvas.texts.stream().anyMatch(text -> text.value().endsWith(shown) || text.value().endsWith("16 for " + price)),
                    canvas.joined());
            assertTrue(view.describe(13, slot -> ItemStack.EMPTY).contains("Diamond x16 for " + price));
            assertHides(canvas, price, price.replace(" coins", ""));
        }
    }

    @Test
    void singleItemsKeepThePlainPrice() {
        String single = "Price: 1,234,567 coins each\nPer purchase: 1 item\nStock: 128\nSold: 0\n" + INBOX;
        assertShows(show(new Rect(37, 21, 325, 150), DecisionView.REMOVE, "Diamond", single), "1,234,567");
    }

    @Test
    void orderPriceAlwaysSaysThatItIsPerItem() {
        assertEquals(List.of("6 coins each", "6 each"), question(DecisionView.CANCEL_ORDER, "Blaze Rod", ORDER).terms());
        assertEquals(List.of("$6.00 each", "$6.00 each"),
                question(DecisionView.CANCEL_ORDER, "Blaze Rod", ORDER.replace("6 coins", "$6.00")).terms());
    }

    @Test
    void soldItemsAreNotPromisedBack() {
        String small = show(SMALL, DecisionView.REMOVE, "Diamond", OWN).joined();
        assertTrue(small.contains("Unsold items go to your inbox") && small.contains("128 items in stock now"), small);
        assertFalse(small.contains("You get back"), small);
        assertEquals(List.of("Remove listing", "Unsold items go to your inbox"), view.describe(11, slot -> ItemStack.EMPTY));
    }

    @Test
    void aGameForCoinsShowsWhoAsksThePriceAndTheBalance() {
        ViewCanvas canvas = show(LARGE, DecisionView.REQUEST, "Alex", GAME);
        assertShows(canvas, "Play Connect four for coins?", "You pay", "100 coins", "2,500 coins", "2,400 coins", "Alex", "wants to play",
                "Connect four", "You pay when the game starts", "Play for 100 coins", "Cancel");
        String small = show(SMALL, DecisionView.REQUEST, "Alex", GAME).joined();
        assertTrue(small.contains("You pay 100 coins") && small.contains("Alex") && small.contains("2,500"), small);
        assertEquals(List.of("Play for 100 coins", "You pay 100 coins"), view.describe(11, slot -> ItemStack.EMPTY));
        assertShows(show(LARGE, DecisionView.REQUEST, "Alex", GAME.replace("2,500", "99")), "You do not have enough coins");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "Balance: 5 coins", "wants to play Connect four for 100 coins.", "wants something\nBalance: 5 coins"})
    void aRequestWithoutPriceOrBalanceIsNotGuessed(String lore) {
        assertFalse(supports(DecisionView.REQUEST, lore));
    }

    @Test
    void theSameViewFollowsTheTitle() {
        show(LARGE, DecisionView.REMOVE, "Diamond", OWN);
        assertShows(show(LARGE, DecisionView.CANCEL_ORDER, "Blaze Rod", ORDER), "Cancel your buy order?");
        assertHides(draw(ViewCanvas.FONT, -1), "Remove listing?");
        assertShows(show(LARGE, DecisionView.REMOVE, "Diamond", OWN), "Remove listing?");
    }

    @Test
    void narratorHearsTheConsequence() {
        show(LARGE, DecisionView.REMOVE, "Diamond", OWN);
        assertEquals(List.of("Remove listing?", "Diamond x16 for 320 coins", "Unsold items go to your inbox", "128 items in stock now", "No longer for sale",
                "You keep everything that is not sold"), view.describe(13, slot -> ItemStack.EMPTY));
        show(LARGE, DecisionView.REMOVE, "Remove Iron Ingot", "");
        assertEquals(List.of("Remove listing", "Remaining stock is cleared"), view.describe(11, slot -> ItemStack.EMPTY));
        show(LARGE, DecisionView.CANCEL_ORDER, "Blaze Rod", ORDER);
        assertEquals("Keep order", view.describe(15, slot -> ItemStack.EMPTY).getFirst());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "2,500 coins   | 500 coins   | 2,500     | 2,000     | true",
            "2500 coins    | 500 coins   | 2500      | 2000      | true",
            "$1,000.50     | $0.75       | $1,000.50 | $999.75   | true",
            "500 coins     | 500 coins   | 500       | 0         | true",
            "499 coins     | 500 coins   | 499       | ''        | false",
            "500 coins     | 1 coin      | 500       | 499       | true",
            "1 coin        | 500 coins   | 1         | ''        | false",
            "1.00 coin     | 0.25 coins  | 1.00      | 0.75      | true",
            "500 coins     | 1 token     | 500       | ''        | true",
            "500 coins     | 2 coin      | 500       | ''        | true",
            "500 coins     | $1          | 500       | ''        | true",
            "a lot         | 500 coins   | a lot     | ''        | true"
    })
    void balanceAfterwardsIsOnlyToldWhenItIsCertain(String balance, String cost, String now, String after, boolean enough) {
        assertEquals(new Purse(now, after, enough), Purse.of(balance, cost));
        assertEquals(new Purse("2,500", "3,000", true), Purse.of("2,500 coins", "500 coins", false));
    }

    @ParameterizedTest
    @CsvSource({"24h 0m, 24 hours", "1h 0m, 1 hour", "36h 30m, 36h 30m", "30m 0s, 30 minutes", "0m 45s, 45 seconds", "a while, a while"})
    void timeIsWrittenOut(String server, String shown) {
        assertEquals(shown, question(DecisionView.FEATURE, "Diamond", FEATURE.replace("24h 0m", server)).time());
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "551, 271", "524, 238", "480, 230", "364, 172", "325, 150", "300, 140", "299, 140", "244, 150", "228, 130"})
    void everythingFitsWithoutOverlapInBothFonts(int width, int height) {
        Rect area = new Rect(37, 21, width, height);
        for (int advance : new int[]{5, 6}) {
            Font font = ViewCanvas.font(new Glyphs(advance));
            for (Case shown : CASES) {
                for (String name : List.of(shown.name(), shown.name().startsWith("Remove ") ? "Remove " + LONG_NAME : LONG_NAME)) {
                    List<MenuEntry> entries = entries(name, shown.lore());
                    assertTrue(view.supports(shown.title(), entries), shown.toString());
                    MenuLayout layout = view.arrange(area, entries, "", 0);
                    assertEquals(List.of(13, 11, 15), layout.cells().stream().map(Cell::slot).toList());
                    assertApart(area, layout.cells());
                    for (int pointed : new int[]{-1, 11, 15}) {
                        ViewCanvas canvas = draw(font, pointed);
                        canvas.assertInside(area);
                        canvas.assertTextsApart();
                    }
                }
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "551, 271", "364, 172", "325, 150", "244, 150", "228, 130"})
    void everyWindowNamesTheConsequence(int width, int height) {
        Rect area = new Rect(37, 21, width, height);
        assertTrue(show(area, DecisionView.REMOVE, "Remove Iron Ingot", "").joined().contains("is cleared"));
        String own = show(area, DecisionView.REMOVE, "Diamond", OWN).joined();
        assertTrue(own.contains("128") && own.contains("inbox"), own);
        String feature = show(area, DecisionView.FEATURE, "Diamond", FEATURE).joined();
        assertTrue(feature.contains("500") && feature.contains("24 hours") && feature.contains("2,500"), feature);
        assertTrue(show(area, DecisionView.SLOT, "Extra shop slot", PLACE).joined().contains("1,000"));
        String order = show(area, DecisionView.CANCEL_ORDER, "Blaze Rod", ORDER).joined();
        assertTrue(order.contains("40 of 64") && order.contains("Unused coins"), order);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 40, 120})
    void tinyAreasAreHarmless(int size) {
        for (Case shown : CASES) {
            assertDoesNotThrow(() -> show(new Rect(0, 0, size, size), shown.title(), shown.name(), shown.lore()));
        }
    }

    private ViewCanvas show(Rect area, String title, String name, String lore) {
        List<MenuEntry> entries = entries(name, lore);
        assertTrue(view.supports(title, entries), title + ": " + lore);
        view.arrange(area, entries, "", 0);
        return draw(ViewCanvas.FONT, -1);
    }

    private ViewCanvas draw(Font font, int pointed) {
        ViewCanvas canvas = new ViewCanvas();
        view.draw(canvas, font, slot -> new ItemStack(Items.DIAMOND, 16), pointed);
        return canvas;
    }

    private boolean supports(String title, String lore) {
        return view.supports(title, entries("Diamond", lore));
    }

    private static Question question(String title, String name, String lore) {
        return Question.of(title, entry(13, name, lore));
    }

    private static void assertShows(ViewCanvas canvas, String... values) {
        for (String value : values) {
            assertTrue(canvas.shows(value), "Missing: " + value + " in: " + canvas.joined());
        }
    }

    private static void assertHides(ViewCanvas canvas, String... values) {
        for (String value : values) {
            assertFalse(canvas.shows(value), value + " in: " + canvas.joined());
        }
    }

    private static List<MenuEntry> entries(String name, String lore) {
        return List.of(entry(11, "Confirm", ""), entry(13, name, lore), entry(15, "Cancel", ""));
    }

    private static MenuEntry entry(int slot, String name, String lore) {
        return new MenuEntry(slot, name, lore, MenuKind.SHOP.role(DecisionView.REMOVE, 3, slot));
    }

    private static void assertApart(Rect area, List<Cell> cells) {
        List<Rect> boxes = new ArrayList<>();
        for (Cell cell : cells) {
            Rect box = new Rect(cell.x(), cell.y(), cell.width(), cell.height());
            assertTrue(box.width() > 0 && box.height() >= 16, cell + " is too small");
            assertEquals(box, box.intersect(area), "outside the area");
            for (Rect other : boxes) {
                Rect overlap = box.intersect(other);
                assertTrue(overlap.width() == 0 || overlap.height() == 0, box + " covers " + other);
            }
            boxes.add(box);
        }
    }

    private static final class Glyphs extends FontSet {
        private final int advance;

        private Glyphs(int advance) {
            super(null, Style.DEFAULT_FONT);
            this.advance = advance;
        }

        @Override
        public GlyphInfo getGlyphInfo(int character, boolean filterFishyGlyphs) {
            return new Glyph(advance);
        }
    }

    private record Glyph(float advance) implements GlyphInfo {
        @Override
        public float getAdvance() {
            return advance;
        }

        @Override
        public BakedGlyph bake(Function<SheetGlyphInfo, BakedGlyph> stitcher) {
            throw new UnsupportedOperationException();
        }
    }
}
