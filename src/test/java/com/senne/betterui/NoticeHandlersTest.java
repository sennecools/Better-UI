package com.senne.betterui;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

class NoticeHandlersTest {
    private final List<String> shown = new ArrayList<>();

    @BeforeEach
    void register() {
        NoticeHandlers.level(data -> shown.add("level " + data));
        NoticeHandlers.notices((kind, data) -> shown.add(kind.id() + " " + data));
    }

    @Test
    void aNoticeGoesToTheHandlerOfItsKind() {
        NoticeHandlers.receive("level.popup", "{\"level\":5}");
        NoticeHandlers.receive("shop.sales", "{}");
        NoticeHandlers.receive("level.gains", "{}");

        assertEquals(List.of("level {\"level\":5}", "shop.sales {}", "level.gains {}"), shown);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"shop.unknown | {}", "shop.sales | [1]", "shop.sales | {", "shop.sales | ''", "level.popup | 5"})
    void anUnknownKindAndBadJsonAreIgnored(String kind, String json) {
        NoticeHandlers.receive(kind, json);

        assertEquals(List.of(), shown);
    }

    @Test
    void dataThatAHandlerCannotReadDoesNotReachTheGame() {
        NoticeHandlers.level(data -> data.get("level").getAsInt());

        assertDoesNotThrow(() -> NoticeHandlers.receive("level.popup", "{}"));
    }
}
