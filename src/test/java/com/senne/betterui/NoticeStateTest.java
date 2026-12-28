package com.senne.betterui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NoticeStateTest {
    private static final String UPDATES_OFF = "{'notices':{'quiet':false,'kinds':{'ui.updates':false,'event.bar':true}}}";
    private static final String UPDATES_ON = "{'notices':{'quiet':false,'kinds':{'ui.updates':true}}}";
    private static final NoticeState MUTED = new NoticeState(false, Map.of(NoticeKind.UI_UPDATES, false));
    private static final BooleanSupplier NEVER = () -> {
        throw new AssertionError("asked the server again");
    };

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterEach
    void leaveServer() {
        ClientUi.onLoggingOut(null);
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @Test
    void readsTheKnownKindsInTheOrderOfThePage() {
        NoticeState state = parse("""
                {'notices':{'quiet':true,'kinds':{'ui.updates':true,'shop.sales':false,'event.bar':false,
                'event.not_known_yet':false,'level.popup':'off','level.gains':null,'inbox.items':0,'shop.orders':[]}}}""");

        assertEquals(new NoticeState(true, Map.of(NoticeKind.EVENT_BAR, false, NoticeKind.SHOP_SALES, false,
                NoticeKind.UI_UPDATES, true)), state);
        assertEquals(List.of(NoticeKind.EVENT_BAR, NoticeKind.SHOP_SALES, NoticeKind.UI_UPDATES), List.copyOf(state.kinds().keySet()));
    }

    @Test
    void readsTheChoiceForTradeRequests() {
        assertSame(NoticeKind.TRADE_REQUEST, NoticeKind.find("trade.request"));
        assertSame(NoticeKind.Group.SHOP, NoticeKind.TRADE_REQUEST.group());

        NoticeState state = parse("{'notices':{'quiet':false,'kinds':{'trade.request':false,'coinflip.invite':true}}}");

        assertFalse(state.on(NoticeKind.TRADE_REQUEST));
        assertTrue(state.on(NoticeKind.COINFLIP_INVITE));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{'notices':null}", "{'notices':[]}", "{'notices':'off'}", "{'notices':{}}",
        "{'notices':{'kinds':null}}", "{'notices':{'kinds':[false]}}", "{'notices':{'quiet':3,'kinds':{}}}",
        "{'events':{'ui.updates':false}}"})
    void withoutAUsableSectionNothingIsOffAndNothingCanBeChanged(String json) {
        NoticeState state = parse(json);

        assertEquals(NoticeState.NONE, state);
        for (NoticeKind kind : NoticeKind.values()) {
            assertTrue(state.on(kind));
            assertSame(state, state.with(kind, false));
        }
    }

    @Test
    void readsWhatTheServerWrites() throws Exception {
        ServerPlayer player = NoticesTest.player();
        assertEquals(new NoticeState(false, Map.of(NoticeKind.UI_UPDATES, true)), sent(player));

        Notices.setQuiet(player, true);
        assertEquals(new NoticeState(true, Map.of(NoticeKind.UI_UPDATES, false)), sent(player));

        Notices.set(player, "ui.updates", true);
        assertEquals(new NoticeState(true, Map.of(NoticeKind.UI_UPDATES, true)), sent(player));
    }

    private static NoticeState sent(ServerPlayer player) {
        JsonObject snapshot = new JsonObject();
        snapshot.add("notices", Notices.read(player));
        return parse(snapshot.toString());
    }

    @Test
    void aClickChangesOnlyItsOwnKind() {
        NoticeState before = new NoticeState(true, Map.of(NoticeKind.EVENT_BAR, false, NoticeKind.UI_UPDATES, false));

        NoticeState after = before.with(NoticeKind.EVENT_BAR, true);

        assertTrue(after.on(NoticeKind.EVENT_BAR));
        assertFalse(after.on(NoticeKind.UI_UPDATES));
        assertTrue(after.quiet());
        assertFalse(before.on(NoticeKind.EVENT_BAR));
        assertEquals(before, after.with(NoticeKind.EVENT_BAR, false));
    }

    @Test
    void theTopSwitchTurnsEveryKindOffAndOnlyTheServerKnowsWhatComesBack() {
        NoticeState before = new NoticeState(false, Map.of(NoticeKind.EVENT_BAR, false, NoticeKind.UI_UPDATES, true));
        NoticeState quiet = new NoticeState(true, Map.of(NoticeKind.EVENT_BAR, false, NoticeKind.UI_UPDATES, false));
        assertEquals(before, before.withQuiet(false));
        assertEquals(quiet, before.withQuiet(true));

        NoticeState exception = quiet.with(NoticeKind.EVENT_BAR, true);
        assertEquals(exception, exception.withQuiet(true), "a repeat keeps the exception");
        assertEquals(exception.kinds(), exception.withQuiet(false).kinds());
        assertFalse(exception.withQuiet(false).quiet());
    }

    @Test
    void theClientKeepsTheLastStateUntilItLeavesTheServer() {
        assertNull(ClientUi.notices());

        ClientUi.snapshot(json(UPDATES_OFF));
        assertFalse(ClientUi.notices().on(NoticeKind.UI_UPDATES));
        ClientUi.snapshot("{");
        ClientUi.snapshot("[]");
        assertFalse(ClientUi.notices().on(NoticeKind.UI_UPDATES), "an unreadable snapshot says nothing about the choice");
        ClientUi.snapshot(json(UPDATES_ON));
        assertTrue(ClientUi.notices().on(NoticeKind.UI_UPDATES));

        ClientUi.snapshot(json(UPDATES_OFF));
        ClientUi.onLoggingOut(null);
        assertNull(ClientUi.notices());
    }

    @Test
    void anOlderServerAnswersWithoutNotices() {
        ClientUi.snapshot("{\"leveling\":{\"level\":12}}");

        assertEquals(NoticeState.NONE, ClientUi.notices());
        assertTrue(new Updates.ChatGate().isOpen(ClientUi.notices(), NEVER));
    }

    @Test
    void theUpdateMessageFollowsAKnownChoiceWithoutAsking() {
        Updates.ChatGate gate = new Updates.ChatGate();

        assertFalse(gate.isOpen(MUTED, NEVER));
        assertFalse(gate.isOpen(MUTED, NEVER));
        assertTrue(gate.isOpen(MUTED.with(NoticeKind.UI_UPDATES, true), NEVER));
    }

    @ParameterizedTest
    @EnumSource(value = NoticeKind.class, names = "UI_UPDATES", mode = EnumSource.Mode.EXCLUDE)
    void noOtherKindHoldsTheUpdateMessageBack(NoticeKind other) {
        NoticeState state = new NoticeState(true, Map.of(other, false, NoticeKind.UI_UPDATES, true));

        assertTrue(new Updates.ChatGate().isOpen(state, NEVER));
    }

    @Test
    void theUpdateMessageAsksOnceAndWaitsForTheAnswer() {
        Updates.ChatGate gate = new Updates.ChatGate();
        List<String> asked = new ArrayList<>();
        BooleanSupplier ask = () -> asked.add("snapshot");

        for (int tick = 0; tick < Updates.ANSWER_TICKS; tick++) {
            assertFalse(gate.isOpen(null, ask));
        }
        assertEquals(1, asked.size());
        assertFalse(gate.isOpen(MUTED, ask), "a late answer still counts");
        assertTrue(gate.isOpen(null, ask), "a server that never answers does not hide it");
        assertEquals(1, asked.size());

        gate.reset();
        assertFalse(gate.isOpen(null, ask));
        assertEquals(2, asked.size(), "the next server is asked again");
    }

    @Test
    void aServerWithoutTheModNeverHoldsTheUpdateMessageBack() {
        assertTrue(new Updates.ChatGate().isOpen(null, () -> false));
    }

    private static NoticeState parse(String text) {
        return NoticeState.parse(JsonParser.parseString(json(text)).getAsJsonObject());
    }

    private static String json(String text) {
        return text.replace('\'', '"');
    }
}
