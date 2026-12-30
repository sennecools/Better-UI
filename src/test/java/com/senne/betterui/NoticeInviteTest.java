package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.senne.betterui.HubLayout.Rect;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class NoticeInviteTest {
    private static final NoticeInvite.Keys KEYS = new NoticeInvite.Keys("Y", "N");
    private static final NoticeInvite.Keys LONG_KEYS = new NoticeInvite.Keys("Right Control + Keypad Enter", "Left Shift + Mouse Button 12");
    private static final int X = 100;
    private static final int Y = 20;

    private final ViewCanvas canvas = new ViewCanvas();

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
        Minecraft.getInstance().getWindow().setGuiScale(3);
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    private static JsonObject request(String text) {
        JsonObject data = new JsonObject();
        data.addProperty("text", text);
        data.addProperty("requestId", UUID.randomUUID().toString());
        data.addProperty("hint", "Open the chat to accept");
        return data;
    }

    private static JsonObject timed(JsonObject data) {
        data.addProperty("createdAt", 1_000_000L);
        data.addProperty("sentAt", 1_002_000L);
        data.addProperty("expiresAt", 1_030_000L);
        return data;
    }

    private static NoticeQueue.Card card(NoticeKind kind, JsonObject data) {
        return NoticeQueue.Card.read(kind, data);
    }

    private void draw(NoticeInvite.Keys keys, NoticeQueue.Card card, double q, long elapsed) {
        NoticeInvite.draw(canvas, ViewCanvas.FONT, keys, card, X, Y, q, elapsed);
    }

    private static int height(NoticeInvite.Keys keys, NoticeQueue.Card card) {
        return NoticeInvite.height(ViewCanvas.FONT, keys, card);
    }

    private void assertInBox(NoticeInvite.Keys keys, NoticeQueue.Card card) {
        canvas.assertInside(new Rect(X + 14, Y + 26, 181 - 14, height(keys, card) - 1 - 26));
        assertTrue(canvas.pose().clear());
    }

    @Test
    void tradeAsMockedUp() {
        NoticeQueue.Card card = card(NoticeKind.TRADE_REQUEST, timed(request("Efe wants to trade")));

        draw(KEYS, card, 1, 0);

        assertEquals("Efe wants to trade with you [Y] Accept [N] Decline 28s", canvas.joined());
        assertEquals(Y + 28, canvas.text("Efe wants to trade with you").area().y());
        assertEquals(Y + 42, canvas.text("[Y]").area().y());
        assertEquals(Y + 42, canvas.text("[N]").area().y());
        assertEquals(0xFF55FF55, canvas.color("[Y]"));
        assertEquals(0xFFFF5555, canvas.color("[N]"));
        assertEquals(71, height(KEYS, card));
        assertInBox(KEYS, card);
    }

    @ParameterizedTest
    @CsvSource({"0, 28s, 135", "14000, 14s, 68", "27001, 1s, 5", "28000, 0s, 0", "90000, 0s, 0"})
    void theBarShowsWhatIsLeftOfTheRealTime(long elapsed, String time, int filled) {
        NoticeQueue.Card card = card(NoticeKind.TRADE_REQUEST, timed(request("Efe wants to trade")));

        draw(KEYS, card, 1, elapsed);

        assertTrue(canvas.shows(time), canvas.joined());
        int drawn = canvas.fills.stream().filter(fill -> fill.color() == 0xFF1B9BD1).mapToInt(fill -> fill.area().width()).sum();
        assertEquals(filled, drawn);
    }

    @ParameterizedTest
    @CsvSource({"27999, true", "28000, false", "90000, false"})
    void onceExpiredTheKeysMakeRoomForTheWord(long elapsed, boolean answerable) {
        NoticeQueue.Card card = card(NoticeKind.TRADE_REQUEST, timed(request("Efe wants to trade")));

        draw(KEYS, card, 1, elapsed);

        assertEquals(answerable, canvas.shows("Accept"), canvas.joined());
        assertEquals(answerable, canvas.shows("[N]"), canvas.joined());
        assertEquals(!answerable, canvas.shows("Expired"), canvas.joined());
        assertTrue(canvas.shows("Efe wants to trade with you"), canvas.joined());
        if (!answerable) {
            assertEquals(Y + 42, canvas.text("Expired").area().y());
        }
        assertInBox(KEYS, card);
    }

    @ParameterizedTest
    @CsvSource({"99, 99s", "100, 1:40", "605, 10:05"})
    void longTimesReadAsMinutes(long seconds, String shown) {
        assertEquals(shown, NoticeInvite.time(seconds));
    }

    @Test
    void withoutAnExpiryThereIsNoBarAndTheBoxIsSmaller() {
        NoticeQueue.Card card = card(NoticeKind.TRADE_REQUEST, request("Efe wants to trade"));

        draw(KEYS, card, 1, 0);

        assertTrue(canvas.fills.isEmpty());
        assertEquals(59, height(KEYS, card));
        assertInBox(KEYS, card);
    }

    @ParameterizedTest
    @EnumSource(value = NoticeKind.class, names = {"TRADE_REQUEST", "COINFLIP_INVITE", "GAMES_INVITE"})
    void withoutARequestThereAreNoKeysOnlyTheHint(NoticeKind kind) {
        JsonObject data = request("Efe wants to trade");
        data.remove("requestId");
        NoticeQueue.Card card = card(kind, data);

        draw(KEYS, card, 1, 0);

        assertFalse(canvas.shows("Accept"), canvas.joined());
        assertTrue(canvas.shows("Open the chat to accept"), canvas.joined());
        assertInBox(KEYS, card);
    }

    @Test
    void coinflipShowsACoinTheGameAndWhoAsks() {
        NoticeQueue.Card card = card(NoticeKind.COINFLIP_INVITE, timed(request("Efe wants a coinflip")));

        draw(KEYS, card, 0, 0);

        assertEquals("Coinflip from Efe [Y] Accept [N] Decline 28s", canvas.joined());
        assertTrue(canvas.fills.stream().anyMatch(fill -> fill.color() == 0xFFF7BF45), "no coin");
        assertInBox(KEYS, card);
    }

    @Test
    void theCoinTurns() {
        NoticeQueue.Card card = card(NoticeKind.COINFLIP_INVITE, request("Efe wants a coinflip"));
        draw(KEYS, card, 0, 0);
        var flat = canvas.fills.stream().map(ViewCanvas.Fill::area).toList();
        canvas.fills.clear();

        draw(KEYS, card, 0.15, 0);

        assertFalse(flat.equals(canvas.fills.stream().map(ViewCanvas.Fill::area).toList()));
    }

    @Test
    void gameInviteNamesTheGameAndLeavesTheStakeToTheBar() {
        JsonObject data = timed(request("Efe wants to play Connect four for 500 coins"));
        data.addProperty("game", "Connect four");
        data.addProperty("stake", "500 coins");
        NoticeQueue.Card card = card(NoticeKind.GAMES_INVITE, data);

        draw(KEYS, card, 1, 0);

        assertEquals("Connect four from Efe [Y] Accept [N] Decline 28s", canvas.joined());
        assertInBox(KEYS, card);
    }

    @Test
    void anOldServerKeepsItsOwnGameText() {
        NoticeQueue.Card card = card(NoticeKind.GAMES_INVITE, request("Efe wants to play Connect four for free"));

        draw(KEYS, card, 1, 0);

        assertTrue(canvas.joined().startsWith("Efe wants to play"), canvas.joined());
        assertTrue(canvas.joined().contains("free"), canvas.joined());
        assertInBox(KEYS, card);
    }

    @ParameterizedTest
    @EnumSource(value = NoticeKind.class, names = {"TRADE_REQUEST", "COINFLIP_INVITE", "GAMES_INVITE"})
    void longNamesAndKeysStayInTheBox(NoticeKind kind) {
        JsonObject data = timed(request("WWWWWWWWWWWWWWWW wants to play an extraordinarily long game for 1,000,000,000 coins"));
        data.addProperty("game", "A game with a name that is far too long for one row of the box");
        NoticeQueue.Card card = card(kind, data);

        draw(LONG_KEYS, card, 1, 0);

        assertTrue(canvas.text("Decline").area().y() > canvas.text("Accept").area().y(), "keys on one row");
        assertInBox(LONG_KEYS, card);
    }

    @Test
    void theBoundKeyNamesAreShown() {
        NoticeQueue.Card card = card(NoticeKind.TRADE_REQUEST, request("Efe wants to trade"));

        NoticeInvite.draw(canvas, card, X, Y, 1, 0);

        String accept = canvas.texts.stream().map(ViewCanvas.Text::value).filter(text -> text.startsWith("[")).findFirst().orElseThrow();
        assertTrue(NoticeKeys.acceptLabel().startsWith(accept.substring(1, accept.length() - 1).replace("...", "")), accept);
    }
}
