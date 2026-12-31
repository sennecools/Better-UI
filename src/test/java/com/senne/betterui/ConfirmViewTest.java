package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.SheetGlyphInfo;
import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ConfirmViewTest {
    // The content of the menu in windows of 960x540, 667x393, 480x270, 427x240 and 320x240.
    private static final Rect LARGE = new Rect(150, 95, 660, 350);
    private static final Rect MEDIUM = new Rect(58, 76, 551, 271);
    private static final Rect SMALL = new Rect(58, 64, 364, 172);
    private static final Rect LOW = new Rect(51, 60, 325, 150);
    private static final Rect LIST = new Rect(38, 60, 244, 150);
    private static final Rect SMALLEST = new Rect(38, 75, 244, 130);
    private static final List<Rect> PICTURES = List.of(LARGE, MEDIUM, SMALL, LOW);
    private static final List<Rect> ALL = List.of(LARGE, MEDIUM, SMALL, LOW, LIST, SMALLEST);

    private static final int MODERN_ADVANCE = 5;
    private static final Font MODERN = ViewCanvas.font(new Glyphs());
    private static final String TIP = "If the price changes, you are asked again";

    private static final String SHOP = "\nShop: Ally's Wares (Ally)\nSold: 120\n";
    private static final String BUNDLE = "Price: 20 coins for 16 items, 1.25 coins each\nPer purchase: 16 items\nStock: 40" + SHOP;
    private static final String SINGLE = "Price: 20 coins each\nPer purchase: 1 item\nStock: 40\nBuys at: 3 coins" + SHOP;
    private static final String OLD = "Price: 20 coins each\nStock: 640\nBuys at: 3 coins" + SHOP;

    private static final String BUY = BUNDLE + "Buying: 32 items (2 purchases)\nTotal: 40 coins\nBalance: 915 coins";
    private static final String BUY_AGAIN = BUNDLE + "Price changed. Now: 20 coins for 16 items\nBuying: 32 items (2 purchases)\nTotal: 40 coins\n"
            + "Balance: 915 coins";
    private static final String BUY_CHANGED = BUNDLE + "Price changed. Now: 20 coins for 16 items\nBuying: 32 items (2 purchases)\nTotal: 40 coins\n"
            + "Balance: 15 coins\nUnavailable: you need 25 coins more";
    private static final String SELL_TERMS = "Selling: 200 items\nUnit price: 3 coins per item\nTotal: 600 coins\nBalance: 915 coins\nBudget left: 5000 coins";
    private static final String SELL = SINGLE + SELL_TERMS;
    private static final String SELL_AGAIN = SINGLE + "Price changed to 3 coins per item\n" + SELL_TERMS;
    private static final String OLD_BUY = OLD + "Price changed to 20 coins\nBuying: 200\nUnit price: 20 coins\nTotal: 4000 coins\nBalance: 9000 coins";
    private static final String OLD_SELL = OLD + "Terms changed, unit price is now 3 coins\nSelling: 200\nUnit price: 3 coins\nTotal: 600 coins\nBalance: 915 coins";
    private static final String ORDER_TERMS = "Selling: 200\nUnit price: 5 coins\nTax: 50 coins\nYou receive: 950 coins\nBuyer: Sam";
    private static final String ORDER = "Terms changed, unit price is now 5 coins\n" + ORDER_TERMS;
    private static final List<String> DEALS = List.of(BUY, BUY_AGAIN, BUY_CHANGED, SELL, SELL_AGAIN, OLD_BUY, OLD_SELL, ORDER_TERMS, ORDER);

    private final ConfirmView view = new ConfirmView();

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @BeforeEach
    void still() {
        Motion.enabled = () -> false;
    }

    @AfterEach
    void stopMoving() {
        Motion.reset();
        Motion.enabled = ChatConfig::menuAnimations;
    }

    @Test
    void purchaseSaysItemsPriceTotalAndBalance() {
        assertFacts(BUY, "You buy", "32 items (2 purchases)", "Price", "20 coins for 16 items", "You pay", "40 coins", "Balance", "915 coins",
                "Shop", "Ally's Wares (Ally)");
        assertFacts(SINGLE + "Buying: 1 item\nTotal: 20 coins\nBalance: 915 coins", "You buy", "1 item", "Price", "20 coins each", "You pay", "20 coins",
                "Balance", "915 coins", "Shop", "Ally's Wares (Ally)");
    }

    @Test
    void saleSaysWhatThePlayerGetsPerItemAndInTotal() {
        assertFacts(SELL, "You sell", "200 items", "Price", "3 coins per item", "You get", "600 coins", "Balance", "915 coins",
                "Shop budget", "5000 coins", "Shop", "Ally's Wares (Ally)");
    }

    @Test
    void oldServersShowTheAmountTheyOnlySendAsANumber() {
        assertFacts(OLD_BUY, "You buy", "200 items", "Price", "20 coins each", "You pay", "4000 coins", "Balance", "9000 coins",
                "Shop", "Ally's Wares (Ally)");
        assertTrue(draw(LARGE, OLD_BUY).shows("Price changed to 20 coins"));
        assertFacts(OLD_SELL, "You sell", "200 items", "Price", "3 coins each", "You get", "600 coins", "Balance", "915 coins",
                "Shop", "Ally's Wares (Ally)");
        assertTrue(draw(LARGE, OLD_SELL).shows("Terms changed, unit price is now 3 coins"));
    }

    @Test
    void sellingToABuyOrderSaysTheAmountAfterTax() {
        assertFacts(ORDER, "You sell", "200 items", "Price", "5 coins each", "Tax", "50 coins", "You get", "950 coins", "Buyer", "Sam");
        assertEquals(UiPalette.RED, draw(LARGE, ORDER).color("Terms changed, unit price is now 5 coins"));
    }

    @Test
    void purchaseIsThePictureOfTheSketch() {
        for (Rect area : List.of(LARGE, MEDIUM)) {
            ViewCanvas canvas = draw(area, BUY);
            assertShows(canvas, "Buy 32x Oak Log?", "You get", "x32", "2 purchases", "You pay", "40 coins", "Ally's Wares", "by Ally", "40 in stock",
                    area == LARGE ? "20 coins for 16 items" : "20 coins for 16", "You", "Your coins",
                    area == LARGE ? "915 coins" : "915", "875 coins", TIP, "Confirm for 40 coins", "Cancel");
            assertEquals(3, canvas.text("Buy 32x Oak Log?").scale());
            assertEquals(3, canvas.text("40 coins").scale());
            assertEquals(UiPalette.TEXT, canvas.color(TIP), "a sentence to read is not grey");
            assertEquals(UiPalette.GREEN, canvas.color("40 in stock"));
            assertTrue(canvas.stacks.stream().anyMatch(stack -> stack.stack().is(Items.BARREL)));
            assertTrue(canvas.text("Ally's Wares").area().right() < canvas.text("You").area().x(), "the buyer is on the right");
            assertLanes(canvas);
        }
    }

    @Test
    void theAmountHasRoomBelowItsLabel() {
        for (Rect area : PICTURES) {
            ViewCanvas canvas = draw(area, BUY);
            Rect label = canvas.text("You pay").area();
            boolean named = area == LARGE || area == MEDIUM;
            Rect amount = canvas.text(named ? "40 coins" : "40").area();
            assertTrue(named || canvas.text("coins").area().y() >= amount.bottom(), "the currency goes below the number");
            assertTrue(amount.y() - label.bottom() >= (named ? 8 : 4), label + " is too close to " + amount);
            assertTrue(label.y() > canvas.text("2 purchases").area().bottom());
        }
    }

    @Test
    void saleToABuyerIsThePictureOfTheSketch() {
        for (Rect area : List.of(LARGE, MEDIUM)) {
            ViewCanvas canvas = draw(area, ORDER_TERMS);
            assertShows(canvas, "Sell 200x Oak Log?", "You sell", "x200", "You receive", "950", "coins", "You", "200 x 5 coins", "Tax", "-50",
                    "Sam", "Buyer", "5 coins each", "Sell for 950 coins", "Cancel");
            assertEquals(UiPalette.ORANGE, canvas.color("-50"));
            assertEquals(canvas.text("-50").area().right(), canvas.text("950").area().right(), "the digits of the sum stand below each other");
            assertTrue(canvas.texts.stream().filter(text -> text.value().equals("coins")).count() >= 2, "both lines of the sum have their currency");
            assertTrue(canvas.text("You").area().right() < canvas.text("Sam").area().x(), "the seller is on the left");
            assertFalse(canvas.stacks.stream().anyMatch(stack -> stack.stack().is(Items.BARREL)));
            assertFalse(canvas.shows(TIP));
            assertLanes(canvas);
        }
        assertEquals(3, draw(LARGE, ORDER_TERMS).text("950 coins").scale());
    }

    @Test
    void theCoinArrowsComeAndGoTogetherAtEveryWidth() {
        for (int width = 320; width <= LARGE.width(); width++) {
            for (String lore : List.of(BUY, ORDER_TERMS)) {
                ViewCanvas canvas = draw(new Rect(37, 21, width, LARGE.height()), lore);
                long arrows = canvas.icons(Icon.LEFT).stream().filter(arrow -> arrow.width() > Icon.LEFT.width()).count();
                assertTrue(arrows == 0 || arrows == 2, arrows + " coin arrows at a width of " + width);
            }
        }
    }

    @Test
    void theCurrencyIsTheOneOfTheServer() {
        String gems = BUY.replace("Total: 40 coins", "Total: 40 gems").replace("Balance: 915 coins", "Balance: 915 gems");
        ViewCanvas canvas = draw(LARGE, gems);
        assertShows(canvas, "40 gems", "915 gems", "875 gems", "Confirm for 40 gems");
        assertFalse(canvas.shows("40 coins") || canvas.shows("915 coins") || canvas.shows("875 coins"), canvas.joined());
    }

    @Test
    void oneCoinIsNotPlural() {
        ViewCanvas canvas = draw(LARGE, BUY.replace("Total: 40 coins", "Total: 1 coin").replace("Balance: 915 coins", "Balance: 2 coins"));
        assertShows(canvas, "2 coins", "Confirm for 1 coin");
        assertEquals(2, canvas.texts.stream().filter(text -> text.value().equals("1 coin")).count(), "the price and what is left");
        assertFalse(canvas.shows("1 coins"), canvas.joined());
    }

    @Test
    void saleToAShopShowsTheShopAndItsBudget() {
        ViewCanvas canvas = draw(LARGE, SELL);
        assertShows(canvas, "Sell 200x Oak Log?", "You receive", "600 coins", "915 coins", "1515 coins", "Ally's Wares", "by Ally", "Budget 5000 coins", "3 coins per item",
                "Sell for 600 coins");
        assertFalse(canvas.shows("40 in stock"), "the stock says nothing about a sale");
        assertFalse(canvas.shows("Tax"), "the server sent no tax");
        assertTrue(canvas.text("You").area().right() < canvas.text("Ally's Wares").area().x());
    }

    @Test
    void amountsTheServerDidNotSendAreNotWorkedOut() {
        for (Rect area : ALL) {
            String order = draw(area, ORDER_TERMS).joined();
            assertFalse(order.contains("1000") || order.contains("1,000") || order.contains("Your coins"), order);
        }
    }

    @Test
    void theCoinsAfterwardsAreShownOnlyWhenTheyAreCertain() {
        for (Rect area : PICTURES) {
            String unit = area == LARGE || area == MEDIUM ? " coins" : "";
            assertEquals(UiPalette.GOLD, draw(area, BUY).color("875" + unit));
            assertEquals(UiPalette.GOLD, draw(area, SELL).color("1515" + unit));
            assertEquals(UiPalette.RED, draw(area, BUY_CHANGED).color("15 coins"));
        }
        assertFalse(draw(LARGE, BUY.replace("Total: 40 coins", "Total: 40 tokens")).joined().contains("875"));
    }

    @Test
    void theAnswersAndTheNoteStandWhereEveryQuestionHasThem() {
        for (Rect area : ALL) {
            PageFrame.Answers answers = PageFrame.of(area).answers();
            MenuLayout layout = view.arrange(area, entries(BUY), "", 0);
            assertEquals(List.of(answers.yes(), answers.no()), List.of(rect(cell(layout, 11)), rect(cell(layout, 15))));
            assertTrue(!PICTURES.contains(area) || draw(-1).text(TIP).area().y() == answers.note().y());
        }
    }

    @ParameterizedTest
    @CsvSource({"50 coins, -50", "$4.00, -$4.00", "2.40 coins, -2.40", "0 coins, 0", "$0.00, $0.00"})
    void taxIsTakenOffUnlessThereIsNone(String tax, String shown) {
        String lore = ORDER_TERMS.replace("Tax: 50 coins", "Tax: " + tax);
        for (Rect area : PICTURES) {
            assertEquals(shown.startsWith("-") ? UiPalette.ORANGE : UiPalette.MUTED, draw(area, lore).color(shown));
        }
    }

    @Test
    void saleWithTaxAsksForTheAmountAfterTax() {
        for (Rect area : ALL) {
            ViewCanvas canvas = draw(area, ORDER_TERMS);
            assertTrue(canvas.shows("Sell for 950 coins") || canvas.shows("Sell for 950"), canvas.joined());
            assertTrue(canvas.shows("Tax"), canvas.joined());
        }
    }

    @Test
    void aChangedPriceIsAskedAgainInBothDirections() {
        List<List<String>> changes = List.of(List.of(BUY_AGAIN, "Price changed. Now: 20 coins for 16 items"),
                List.of(OLD_BUY, "Price changed to 20 coins"), List.of(SELL_AGAIN, "Price changed to 3 coins per item"),
                List.of(OLD_SELL, "Terms changed, unit price is now 3 coins"), List.of(ORDER, "Terms changed, unit price is now 5 coins"),
                List.of(BUY_AGAIN.replace("Price changed. Now: 20 coins for 16 items", "The listing changed, confirm again"),
                        "The listing changed, confirm again"));
        for (Rect area : ALL) {
            for (List<String> change : changes) {
                ViewCanvas canvas = draw(area, change.getFirst());
                assertEquals(change.getLast(), red(canvas));
                assertFalse(canvas.shows(TIP));
                assertEquals(11, view.press(11, 0, false), "the new price can be confirmed");
            }
        }
    }

    @Test
    void theNewTotalReplacesTheOldOne() {
        draw(LARGE, BUY);
        ViewCanvas canvas = draw(LARGE, BUY_AGAIN.replace("Total: 40 coins", "Total: 58 coins"));
        assertShows(canvas, "58 coins", "Confirm for 58 coins");
        assertFalse(canvas.shows("40") || canvas.shows("40 coins") || canvas.shows("Confirm for 40 coins"));
        assertEquals(List.of("Confirm for 58 coins", "Buy 32x Oak Log?"), view.describe(11, slot -> ItemStack.EMPTY));
    }

    @Test
    void smallestWindowKeepsAmountTotalNoticeAndReason() {
        for (String lore : DEALS) {
            ViewCanvas canvas = draw(SMALLEST, lore);
            ConfirmView.Deal deal = ConfirmView.Deal.of(entry(13, "Oak Log", lore));
            for (ConfirmView.Fact fact : deal.facts()) {
                assertTrue(fact.minor() || canvas.shows(fact.label()) && canvas.shows(fact.value()), "Missing " + fact);
            }
            Stream.concat(deal.notices().stream(), Stream.of(deal.reason()))
                    .forEach(note -> assertTrue(canvas.joined().contains(note), "Missing " + note));
        }
    }

    @Test
    void nothingOrdinaryIsCutOff() {
        for (Font font : List.of(ViewCanvas.FONT, MODERN)) {
            for (Rect area : ALL) {
                for (String lore : DEALS) {
                    view.arrange(area, entries(lore), "", 0);
                    ViewCanvas canvas = draw(font, -1);
                    assertTrue(canvas.texts.stream().noneMatch(text -> text.value().endsWith("...")), area + canvas.joined());
                }
            }
        }
    }

    @Test
    void changedPriceAndReasonStandOut() {
        for (Rect area : ALL) {
            assertTrue(red(draw(area, BUY_CHANGED)).endsWith("Price changed. Now: 20 coins for 16 items You need 25 coins more"));
        }
    }

    @Test
    void confirmIsPrimaryOnlyWhileItIsPossible() {
        for (Rect area : ALL) {
            Rect confirm = rect(cell(view.arrange(area, entries(BUY), "", 0), 11));
            Rect face = new Rect(confirm.x() + 1, confirm.y(), confirm.width() - 2, confirm.height());
            assertTrue(draw(-1).fills(face, UiPalette.CYAN));
            assertEquals(UiPalette.BACKDROP, draw(-1).color(PICTURES.contains(area) ? "Confirm for 40 coins" : "Confirm for 40"));
            assertNotEquals(draw(-1).fills, draw(11).fills);
            assertNotEquals(draw(-1).fills, draw(15).fills);
            assertEquals(List.of(11, 15), Stream.of(11, 15).map(slot -> view.press(slot, 0, false)).toList());

            view.arrange(area, entries(BUY_CHANGED), "", 0);
            assertFalse(draw(-1).fills(face, UiPalette.CYAN));
            assertEquals(UiPalette.DISABLED, draw(-1).color("Confirm"));
            assertEquals(draw(-1).fills, draw(11).fills, "A button that does nothing does not light up");
            assertEquals(List.of(-1, 15), Stream.of(11, 15).map(slot -> view.press(slot, 0, false)).toList());
        }
    }

    @Test
    void onlyAPlainClickOnAControlIsForwarded() {
        view.arrange(LARGE, entries(BUY), "", 0);
        assertEquals(-1, view.press(11, 0, true));
        assertEquals(-1, view.press(15, 0, true));
        for (int slot : List.of(13, 12, -1, MenuView.FIRST_VIRTUAL)) {
            assertEquals(-1, view.press(slot, 0, false));
        }
    }

    @Test
    void processingCannotBePressedAgain() {
        for (String lore : List.of(BUY, SELL, ORDER)) {
            view.arrange(LARGE, List.of(entry(11, "Processing...", ""), entry(13, "Oak Log", lore), entry(15, "Cancel", "")), "", 0);
            assertEquals(UiPalette.DISABLED, draw(-1).color("Processing..."));
            assertEquals(draw(-1).fills, draw(11).fills);
            assertEquals(-1, view.press(11, 0, false));
            assertEquals(15, view.press(15, 0, false));
            assertEquals(List.of(), view.describe(11, slot -> ItemStack.EMPTY));
        }
    }

    @Test
    void theNarratorHearsWhatConfirmDoes() {
        view.arrange(LARGE, entries(BUY), "", 0);
        assertEquals(List.of("Confirm for 40 coins", "Buy 32x Oak Log?"), view.describe(11, slot -> ItemStack.EMPTY));
        assertEquals(List.of(), view.describe(13, slot -> ItemStack.EMPTY), "the item keeps its own lines");
        assertEquals(List.of(), view.describe(15, slot -> ItemStack.EMPTY));
        view.arrange(LARGE, entries(ORDER), "", 0);
        assertEquals(List.of("Sell for 950 coins", "Sell 200x Oak Log?"), view.describe(11, slot -> ItemStack.EMPTY));
        view.arrange(LARGE, entries(BUY_CHANGED), "", 0);
        assertEquals(List.of("Confirm", "You need 25 coins more"), view.describe(11, slot -> ItemStack.EMPTY));
        assertTrue(view.ownHeading());
    }

    @Test
    void itemLoreCannotFakeTheDeal() {
        String fake = "Price: 1 coin each\nStock: 5\nShop: Fake (Nobody)\nSold: 1\nBuying: 999\nTotal: 1 coin\nBalance: 2 coins\n";
        assertFacts(fake + BUY, "You buy", "32 items (2 purchases)", "Price", "20 coins for 16 items", "You pay", "40 coins", "Balance", "915 coins",
                "Shop", "Ally's Wares (Ally)");
        assertFacts(fake + ORDER, "You sell", "200 items", "Price", "5 coins each", "Tax", "50 coins", "You get", "950 coins", "Buyer", "Sam");
        for (String lore : List.of(BUY, ORDER)) {
            assertEquals(draw(LARGE, lore).joined(), draw(LARGE, fake + lore).joined());
        }
        assertNull(ConfirmView.Deal.of(entry(13, "Oak Log", "Buying: 999\nTotal: 1 coin\n" + BUNDLE)), "The server sent no amount");
    }

    @Test
    void iconCountIsNeverDrawn() {
        for (Rect area : ALL) {
            for (String lore : List.of(BUY, OLD_BUY, ORDER)) {
                ViewCanvas canvas = draw(area, lore);
                assertFalse(canvas.shows("64") || canvas.shows("x64"), "The stack has 64 items");
            }
        }
    }

    @Test
    void unknownServerLinesStayVisible() {
        for (Rect area : List.of(LARGE, MEDIUM, SMALL)) {
            String shown = draw(area, BUY + "\nDiscount: 5 coins\nLast chance").joined();
            assertTrue(shown.contains("Discount: 5 coins") && shown.contains("Last chance"), shown);
        }
        String taxed = draw(LARGE, BUY + "\nTax: 5 coins").joined();
        assertTrue(taxed.contains("Tax: 5 coins"), taxed);
    }

    @Test
    void totalsThatDoNotFitAreNotConfirmed() {
        for (String lore : List.of("Selling: 200\nUnit price: 5 coins\nTotal is too large\nBuyer: Sam", SELL.replace("600 coins", "too large"))) {
            ViewCanvas canvas = draw(LARGE, lore);
            assertEquals(UiPalette.RED, canvas.color("Total is too large"));
            assertEquals(UiPalette.RED, canvas.color("Too large"));
            assertFalse(canvas.joined().contains("Sell for"), canvas.joined());
            assertEquals(-1, view.press(11, 0, false));
        }
    }

    @Test
    void anAmountIsWholeOrNotThereAndThenNobodyCanPay() {
        String most = "9,223,372,036,854,775,807";
        for (Rect area : PICTURES) {
            ViewCanvas purchase = draw(area, BUY.replace("Total: 40 ", "Total: " + most + " ").replace("915", most)
                    .replace("Stock: 40", "Stock: 9223372036854775807"));
            assertTrue(purchase.texts.stream().noneMatch(text -> text.value().endsWith("...")), purchase.joined());
            assertEquals(purchase.shows(most) ? 11 : -1, view.press(11, 0, false));
            assertEquals(purchase.shows(most), !view.describe(11, slot -> ItemStack.EMPTY).contains(DecisionView.HIDDEN));
            assertTrue(purchase.shows(most) || area == LOW, purchase.joined());
            ViewCanvas sale = draw(area, ORDER_TERMS.replace("50 coins", most + " coins").replace("Selling: 200", "Selling: 9223372036854775807"));
            assertEquals(sale.shows("Sell") || sale.joined().contains("Sell for"), view.press(11, 0, false) == 11, sale.joined());
            for (ViewCanvas canvas : List.of(purchase, sale)) {
                canvas.assertInside(area);
                canvas.assertTextsApart();
            }
        }
    }

    @Test
    void missingFactsLeaveTheirPlaceEmpty() {
        String bare = "Price: $5.00 each\nStock: Unlimited\nBuying: 16\nTotal: $80.00";
        for (Rect area : ALL) {
            ViewCanvas canvas = draw(area, bare);
            assertFalse(canvas.joined().contains("Your coins") || canvas.joined().contains("by "), canvas.joined());
            assertTrue(canvas.shows("$80.00") && canvas.shows(PICTURES.contains(area) ? "Confirm for $80.00" : "Confirm"), canvas.joined());
        }
        assertShows(draw(LARGE, bare), "Shop", "Unlimited stock", "$5.00 each");
    }

    @Test
    void otherMenusAreLeftToTheOrdinaryLayout() {
        assertTrue(ConfirmView.supports(entries(BUY)));
        assertFalse(ConfirmView.supports(List.of()));
        for (String lore : List.of("", BUNDLE, BUNDLE + "Buying: 32 items (2 purchases)", "Buying: 5\nTotal: 5 coins")) {
            assertFalse(ConfirmView.supports(entries(lore)), lore);
        }
        assertEquals(List.of(), view.arrange(LARGE, List.of(entry(13, "Shop not found", ""), entry(15, "Cancel", "")), "", 0).cells());
        assertDoesNotThrow(() -> draw(-1));
        assertEquals(-1, view.press(15, 0, false));
        assertEquals(List.of(), view.describe(15, slot -> ItemStack.EMPTY));
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "660, 330", "551, 271", "524, 218", "420, 172", "364, 172", "364, 152", "325, 150", "300, 150", "244, 150", "244, 130",
            "660, 130", "244, 350"})
    void everythingFitsWithoutOverlap(int width, int height) {
        Rect area = new Rect(37, 21, width, height);
        List<String> deals = new ArrayList<>(DEALS);
        deals.add(BUY_CHANGED.replace("25 coins", "1,234,567.89 coins"));
        deals.add(BUY.replace("40 coins", "1,234,567.89 coins").replace("915", "9,234,567.89"));
        deals.add(ORDER.replace("50 coins", "1,234,567.89 coins"));
        for (Font font : List.of(ViewCanvas.FONT, MODERN)) {
            for (String lore : deals) {
                for (String name : List.of("Oak Log", "Enchanted Netherite Chestplate of the Ancient City and the Deep Dark")) {
                    MenuLayout layout = view.arrange(area, List.of(entry(11, "Confirm", ""), entry(13, name, lore), entry(15, "Cancel", "")), "", 0);
                    assertEquals(List.of(13, 11, 15), layout.cells().stream().map(Cell::slot).toList());
                    assertApart(area, layout.cells().stream().map(ConfirmViewTest::rect).toList());
                    ViewCanvas canvas = draw(font, 11);
                    canvas.assertInside(area);
                    canvas.assertTextsApart();
                    for (ViewCanvas.Text text : canvas.texts) {
                        assertTrue(canvas.stacks.stream().noneMatch(stack -> overlaps(stack.area(), text.area())), text + " covers an item");
                    }
                    for (int slot : List.of(11, 15)) {
                        Rect button = rect(cell(layout, slot));
                        List<ViewCanvas.Text> labels = canvas.texts.stream().filter(text -> overlaps(button, text.area())).toList();
                        assertEquals(1, labels.size(), labels.toString());
                        assertEquals(labels.getFirst().area(), labels.getFirst().area().intersect(button));
                    }
                }
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "660, 330", "551, 271", "524, 218", "419, 330", "364, 172", "364, 152", "325, 150", "244, 150", "244, 130"})
    void doubleClickOnAnAmountCannotConfirm(int width, int height) {
        Rect area = new Rect(0, 0, width, height);
        List<MenuEntry> listing = new ArrayList<>(List.of(listing(4, "Oak Log", BUNDLE), listing(27, "Back", "")));
        IntStream.of(10, 11, 12, 13, 19, 20, 21, 22, 23).forEach(slot -> listing.add(listing(slot, "Buy 16 items", "Total: 20 coins")));
        Rect confirm = rect(cell(view.arrange(area, entries(BUY), "", 0), 11));
        ListingView amounts = new ListingView();
        for (int page = 0; page < 2; page++) {
            for (Cell cell : amounts.arrange(area, listing, "", page).cells()) {
                assertTrue(cell.slot() == 27 || !overlaps(rect(cell), confirm), cell + " is where Confirm appears");
            }
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 40, 120, 320})
    void tinyAreasAreHarmless(int size) {
        assertDoesNotThrow(() -> {
            for (Rect area : List.of(new Rect(0, 0, size, size), new Rect(0, 0, 660, size), new Rect(0, 0, size, 350))) {
                for (String lore : DEALS) {
                    draw(area, lore);
                }
            }
        });
    }

    private static void assertFacts(String lore, String... expected) {
        ConfirmView.Deal deal = ConfirmView.Deal.of(entry(13, "Oak Log", lore));
        assertEquals(List.of(expected), deal.facts().stream().flatMap(fact -> Stream.of(fact.label(), fact.value())).toList());
    }

    private static void assertShows(ViewCanvas canvas, String... expected) {
        for (String text : expected) {
            assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
        }
    }

    // The item goes to the right and the coins go to the left, on both sides of each.
    private static void assertLanes(ViewCanvas canvas) {
        List<Rect> right = canvas.icons(Icon.RIGHT).stream().filter(arrow -> arrow.width() > Icon.RIGHT.width()).toList();
        assertEquals(2, right.size(), "the arrow between your coins is small");
        assertEquals(2, canvas.icons(Icon.LEFT).size());
        int items = right.getFirst().y();
        assertTrue(canvas.icons(Icon.LEFT).stream().allMatch(arrow -> arrow.y() > items));
    }

    private static String red(ViewCanvas canvas) {
        return String.join(" ", canvas.texts.stream().filter(text -> text.color() == UiPalette.RED).map(ViewCanvas.Text::value).toList());
    }

    private ViewCanvas draw(Rect area, String lore) {
        view.arrange(area, entries(lore), "", 0);
        return draw(-1);
    }

    private ViewCanvas draw(int pointed) {
        return draw(ViewCanvas.FONT, pointed);
    }

    private ViewCanvas draw(Font font, int pointed) {
        ViewCanvas canvas = new ViewCanvas();
        view.draw(canvas, font, slot -> new ItemStack(Items.OAK_LOG, 64), pointed);
        return canvas;
    }

    private static List<MenuEntry> entries(String lore) {
        return List.of(entry(11, "Confirm", ""), entry(13, "Oak Log", lore), entry(15, "Cancel", ""));
    }

    private static MenuEntry entry(int slot, String name, String lore) {
        return new MenuEntry(slot, name, lore, MenuKind.SHOP.role("Confirm purchase", 3, slot));
    }

    private static MenuEntry listing(int slot, String name, String lore) {
        return new MenuEntry(slot, name, lore, MenuKind.SHOP.role(ListingView.TITLE, 4, slot));
    }

    private static Cell cell(MenuLayout layout, int slot) {
        return layout.cells().stream().filter(cell -> cell.slot() == slot).findFirst().orElseThrow();
    }

    private static Rect rect(Cell cell) {
        return new Rect(cell.x(), cell.y(), cell.width(), cell.height());
    }

    private static boolean overlaps(Rect one, Rect other) {
        Rect shared = one.intersect(other);
        return shared.width() > 0 && shared.height() > 0;
    }

    private static void assertApart(Rect area, List<Rect> rects) {
        for (int i = 0; i < rects.size(); i++) {
            Rect rect = rects.get(i);
            assertTrue(rect.width() > 0 && rect.height() >= 8, rect + " is too small");
            assertEquals(rect, rect.intersect(area), "Outside the area");
            for (Rect other : rects.subList(i + 1, rects.size())) {
                assertFalse(overlaps(rect, other), rect + " covers " + other);
            }
        }
    }

    /** The characters of the modern style, one pixel narrower than those of {@link ViewCanvas#FONT}. */
    private static final class Glyphs extends FontSet {
        private Glyphs() {
            super(null, Style.DEFAULT_FONT);
        }

        @Override
        public GlyphInfo getGlyphInfo(int character, boolean filterFishyGlyphs) {
            return new Glyph(MODERN_ADVANCE);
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
