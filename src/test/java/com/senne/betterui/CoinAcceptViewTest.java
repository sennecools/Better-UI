package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CoinAcceptViewTest {
    // The content of the menu in windows of 960x540, 667x393 and 480x270.
    private static final Rect LARGE = new Rect(150, 110, 660, 350);
    private static final Rect MEDIUM = new Rect(58, 76, 551, 271);
    private static final Rect SMALL = new Rect(58, 64, 364, 172);
    private static final List<Rect> SIZES = List.of(LARGE, MEDIUM, SMALL);

    private static final String TERMS = "Stake: 100 coins\nYour side: Tails\nWinner receives: 190 coins";
    private static final String GONE = "That challenge is no longer open";

    private final CoinAcceptView view = new CoinAcceptView();

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @Test
    void theQuestionShowsWhatTheServerSent() {
        for (Rect area : SIZES) {
            ViewCanvas canvas = draw(area, open("Alex", TERMS), -1);
            for (String text : List.of("Flip a coin against Alex?", "Alex", "You", "Heads", "Tails", "100 coins", "Winner gets", "190 coins",
                    "Already in", "Accept for 100 coins", "Cancel")) {
                assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
            }
            assertEquals(2, canvas.texts.stream().filter(text -> text.value().equals("100 coins")).count(), "the stake of both players");
            assertEquals(UiPalette.TEXT, canvas.color("Winner gets"));
            assertEquals(UiPalette.GOLD, canvas.color("190 coins"));
            assertFalse(canvas.joined().contains("200"), "the server keeps a fee, so the prize is not twice the stake");
            assertFalse(canvas.joined().contains("..."), canvas.joined());
        }
    }

    @Test
    void everyPlayerHasTheirOwnSide() {
        for (Rect area : SIZES) {
            ViewCanvas tails = draw(area, open("Alex", TERMS), -1);
            assertTrue(tails.text("Heads").area().right() < tails.text("Tails").area().x(), "you win on tails, on the right");
            ViewCanvas heads = draw(area, open("Alex", TERMS.replace("Tails", "Heads")), -1);
            assertTrue(heads.text("Tails").area().right() < heads.text("Heads").area().x(), "you win on heads, on the right");
        }
    }

    @Test
    void onlyAPlainClickOnAButtonIsForwarded() {
        MenuLayout layout = view.arrange(LARGE, open("Alex", TERMS), "", 0);
        assertEquals(List.of(13, 11, 15), layout.cells().stream().map(Cell::slot).toList());
        PageFrame.Answers answers = PageFrame.of(LARGE).answers();
        assertEquals(List.of(answers.yes(), answers.no()), layout.cells().stream().skip(1)
                .map(cell -> new Rect(cell.x(), cell.y(), cell.width(), cell.height())).toList());
        assertEquals(List.of(11, 15), Stream.of(11, 15).map(slot -> view.press(slot, 0, false)).toList());
        for (int slot : List.of(13, 12, -1, MenuView.FIRST_VIRTUAL)) {
            assertEquals(-1, view.press(slot, 0, false));
        }
        assertEquals(-1, view.press(11, 0, true));
        assertNotEquals(draw(LARGE, open("Alex", TERMS), -1).fills, draw(LARGE, open("Alex", TERMS), 11).fills);
    }

    @Test
    void whileTheServerFlipsNothingCanBePressedAndNoResultIsShown() {
        draw(LARGE, open("Alex", TERMS), -1);
        view.reset();
        ViewCanvas canvas = draw(LARGE, List.of(entry(13, "Flipping...", "")), -1);
        assertTrue(canvas.shows("Flipping...") && canvas.shows("Alex") && canvas.shows("190 coins"), canvas.joined());
        assertFalse(canvas.joined().contains("won") || canvas.joined().contains("Accept for"), canvas.joined());
        assertEquals(-1, view.press(11, 0, false));

        view.arrange(LARGE, List.of(entry(11, "Accept", TERMS), entry(13, "Flipping...", "")), "", 0);
        assertEquals(-1, view.press(11, 0, false), "a menu that is half updated");
        assertEquals(List.of(), view.describe(11, slot -> ItemStack.EMPTY));
    }

    @Test
    void aChallengeThatIsGoneOnlyLeadsBack() {
        for (Rect area : SIZES) {
            draw(area, open("Alex", TERMS), -1);
            ViewCanvas canvas = draw(area, List.of(entry(13, GONE, ""), entry(15, "Back", "")), -1);
            assertEquals(UiPalette.RED, canvas.color(GONE));
            assertTrue(canvas.shows("Back to lobby") || canvas.shows("Back"), canvas.joined());
            assertFalse(canvas.shows("Alex") || canvas.joined().contains("190"), canvas.joined());
            assertEquals(List.of(-1, 15), Stream.of(11, 15).map(slot -> view.press(slot, 0, false)).toList());
            canvas.assertInside(area);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "Stake: 100 coins|Balance: 500 coins", "Stake: 100 coins|Your side: Edge|Winner receives: 200 coins",
            "Your side: Heads|Winner receives: 200 coins", "Stake: 100 coins|Your side: Heads"})
    void unknownTermsKeepTheOrdinaryLayout(String lore) {
        assertFalse(CoinAcceptView.supports(open("Alex", lore.replace('|', '\n'))));
        assertFalse(CoinAcceptView.supports(List.of(entry(15, "Back", ""))));
        assertTrue(CoinAcceptView.supports(open("Alex", TERMS)));
    }

    @Test
    void theNarratorHearsTheWholeDeal() {
        view.arrange(LARGE, open("Alex", TERMS), "", 0);
        assertEquals(List.of("Accept for 100 coins", "Flip a coin against Alex?", "You win on Tails", "Winner gets 190 coins"),
                view.describe(11, slot -> ItemStack.EMPTY));
        assertEquals(List.of("Cancel"), view.describe(15, slot -> ItemStack.EMPTY));
    }

    @Test
    void everythingFitsAndNoAmountIsCutOff() {
        String large = "9,223,372,036,854,775,807";
        String[] lores = {TERMS, TERMS + "\nHouse fee: 5%\nClosing soon", TERMS.replace("100 coins", "$100.00").replace("190 coins", "$190.00"),
                TERMS.replace("100", large).replace("190", large)};
        for (Rect area : List.of(LARGE, MEDIUM, SMALL, new Rect(38, 60, 244, 150))) {
            for (String lore : lores) {
                for (String name : List.of("Alex", "WWWWWWWWWWWWWWWW")) {
                    ViewCanvas canvas = draw(area, open(name, lore), 11);
                    canvas.assertInside(area);
                    canvas.assertTextsApart();
                    assertTrue(canvas.texts.stream().map(ViewCanvas.Text::value).filter(text -> text.contains("9,223"))
                            .allMatch(text -> text.contains(large)), canvas.joined());
                    assertEquals(lore.contains(large) && area != LARGE ? -1 : 11, view.press(11, 0, false));
                    assertTrue(!lore.contains("House fee") || canvas.color("House fee: 5%") == UiPalette.TEXT, canvas.joined());
                }
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"coins", "gems"})
    void thePrizeGetsSmallerBeforeItLosesItsUnit(String unit) {
        ViewCanvas smaller = draw(SMALL, open("Alex", TERMS.replace("190 coins", "1,250,000 " + unit)), -1);
        assertEquals(1.5F, smaller.text("1,250,000 " + unit).scale());
        assertFalse(smaller.shows(unit), "the unit is not said twice");

        String large = "9,223,372,036,854,775,807";
        ViewCanvas apart = draw(SMALL, open("Alex", TERMS.replace("190 coins", large + " " + unit)), -1);
        assertTrue(apart.text(large).area().bottom() <= apart.text(unit).area().y(), "the unit has its own line below the number");
    }

    private ViewCanvas draw(Rect area, List<MenuEntry> entries, int pointed) {
        view.arrange(area, entries, "", 0);
        ViewCanvas canvas = new ViewCanvas();
        view.draw(canvas, ViewCanvas.FONT, slot -> new ItemStack(Items.PLAYER_HEAD), pointed);
        return canvas;
    }

    private static List<MenuEntry> open(String creator, String lore) {
        return List.of(entry(11, "Accept", lore), entry(13, creator, lore), entry(15, "Back", ""));
    }

    private static MenuEntry entry(int slot, String name, String lore) {
        return new MenuEntry(slot, name, lore, MenuKind.ECONOMY.role("Accept Coinflip?", 3, slot));
    }
}
