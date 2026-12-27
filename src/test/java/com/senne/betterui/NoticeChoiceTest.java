package com.senne.betterui;

import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NoticeChoiceTest {
    private static final String POPUP = "event.popup";
    private static final String BAR = "event.bar";
    private static final String SALES = "shop.sales";

    @Test
    void theFallbackCountsUntilThePlayerChooses() {
        assertTrue(NoticeChoice.DEFAULT.wants(POPUP, true));
        assertFalse(NoticeChoice.DEFAULT.wants(POPUP, false));

        NoticeChoice chosen = NoticeChoice.DEFAULT.with(POPUP, false).with(BAR, true);

        assertFalse(chosen.wants(POPUP, true));
        assertTrue(chosen.wants(BAR, false));
        assertTrue(chosen.wants(SALES, true));
        assertFalse(chosen.wants(SALES, false));
    }

    @Test
    void quietTurnsEverythingOffAndGivesTheEarlierChoiceBack() {
        NoticeChoice earlier = NoticeChoice.DEFAULT.with(POPUP, false).with(BAR, true);

        NoticeChoice quiet = earlier.withQuiet(true);

        assertFalse(quiet.wants(POPUP, true));
        assertFalse(quiet.wants(BAR, true));
        assertFalse(quiet.wants(SALES, true));
        assertEquals(earlier, quiet.withQuiet(false));
    }

    @Test
    void anExceptionBringsOnlyItsOwnKindBackAndNeverChangesTheEarlierChoice() {
        NoticeChoice earlier = NoticeChoice.DEFAULT.with(POPUP, false);

        NoticeChoice exception = earlier.withQuiet(true).with(POPUP, true).with(BAR, true).with(BAR, false);

        assertTrue(exception.wants(POPUP, false));
        assertFalse(exception.wants(BAR, true));
        assertFalse(exception.wants(SALES, true));
        assertEquals(earlier, exception.withQuiet(false));
    }

    @Test
    void repeatingARequestIsHarmlessButANewQuietStartsWithoutExceptions() {
        NoticeChoice exception = NoticeChoice.DEFAULT.withQuiet(true).with(BAR, true);

        assertSame(exception, exception.withQuiet(true));
        assertEquals(exception, exception.with(BAR, true));
        assertFalse(exception.withQuiet(false).withQuiet(true).wants(BAR, true));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", ".", "event", "event.", ".popup", "event.popup.big", "Event.popup", "event popup", "event.popup ",
        "event.popup\n", "event.pop1", "event.a_name_that_is_far_too_long"})
    void anInvalidIdIsNeverSavedAndNeverHidden(String id) {
        NoticeChoice quiet = NoticeChoice.DEFAULT.withQuiet(true);

        assertFalse(NoticeChoice.isKind(id));
        assertSame(NoticeChoice.DEFAULT, NoticeChoice.DEFAULT.with(id, false));
        assertSame(quiet, quiet.with(id, true));
        assertTrue(quiet.wants(id, true));
    }

    @Test
    void aFullChoiceStillChangesButTakesNoNewKind() {
        NoticeChoice full = NoticeChoice.DEFAULT;
        NoticeChoice quiet = NoticeChoice.DEFAULT.withQuiet(true);
        for (int i = 0; i < NoticeChoice.MAX_KINDS; i++) {
            full = full.with(kind(i), false);
            quiet = quiet.with(kind(i), true);
        }

        assertEquals(NoticeChoice.MAX_KINDS, full.chosen().size());
        assertSame(full, full.with(POPUP, false));
        assertTrue(full.with(kind(0), true).wants(kind(0), false));
        assertEquals(NoticeChoice.MAX_KINDS, quiet.exceptions().size());
        assertSame(quiet, quiet.with(POPUP, true));
        assertFalse(quiet.with(kind(0), false).wants(kind(0), true));
    }

    @Test
    void savingAndLoadingKeepsEverything() {
        NoticeChoice chosen = NoticeChoice.DEFAULT.with(POPUP, false).with(SALES, true);
        NoticeChoice quiet = chosen.withQuiet(true).with(BAR, true);

        assertEquals(NoticeChoice.DEFAULT, NoticeChoice.load(NoticeChoice.DEFAULT.save()));
        assertEquals(chosen, NoticeChoice.load(chosen.save()));
        assertEquals(quiet, NoticeChoice.load(quiet.save()));
    }

    @Test
    void loadingNothingGivesTheDefaultAndWritesNothing() {
        CompoundTag empty = new CompoundTag();

        assertEquals(NoticeChoice.DEFAULT, NoticeChoice.load(empty));
        assertTrue(empty.isEmpty());
    }

    @Test
    void loadingSkipsBrokenParts() {
        CompoundTag chosen = new CompoundTag();
        chosen.putBoolean(POPUP, false);
        chosen.putString(BAR, "false");
        chosen.putBoolean("Not A Kind", false);
        ListTag exceptions = new ListTag();
        exceptions.add(StringTag.valueOf(SALES));
        exceptions.add(StringTag.valueOf(SALES));
        exceptions.add(StringTag.valueOf("Not A Kind"));
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("quiet", true);
        tag.put("chosen", chosen);
        tag.put("exceptions", exceptions);

        assertEquals(new NoticeChoice(true, Map.of(POPUP, false), Set.of(SALES)), NoticeChoice.load(tag));
    }

    @Test
    void loadingSurvivesWrongTypes() {
        CompoundTag tag = new CompoundTag();
        tag.putString("quiet", "yes");
        tag.putInt("chosen", 3);
        tag.putString("exceptions", BAR);
        assertEquals(NoticeChoice.DEFAULT, NoticeChoice.load(tag));

        ListTag numbers = new ListTag();
        numbers.add(IntTag.valueOf(1));
        tag.putBoolean("quiet", true);
        tag.put("exceptions", numbers);
        assertEquals(NoticeChoice.DEFAULT.withQuiet(true), NoticeChoice.load(tag));
    }

    @Test
    void loadingNeverTakesMoreThanTheLimit() {
        CompoundTag chosen = new CompoundTag();
        ListTag exceptions = new ListTag();
        IntStream.range(0, NoticeChoice.MAX_KINDS + 10).mapToObj(NoticeChoiceTest::kind).forEach(kind -> {
            chosen.putBoolean(kind, false);
            exceptions.add(StringTag.valueOf(kind));
        });
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("quiet", true);
        tag.put("chosen", chosen);
        tag.put("exceptions", exceptions);

        NoticeChoice loaded = NoticeChoice.load(tag);

        assertEquals(NoticeChoice.MAX_KINDS, loaded.chosen().size());
        assertEquals(NoticeChoice.MAX_KINDS, loaded.exceptions().size());
    }

    @Test
    void exceptionsOnlyExistWhileQuiet() {
        assertEquals(Set.of(), new NoticeChoice(false, Map.of(), Set.of(BAR)).exceptions());
    }

    @ParameterizedTest
    @EnumSource(NoticeKind.class)
    void everyKindOfThePageCanBeSaved(NoticeKind kind) {
        assertTrue(NoticeChoice.isKind(kind.id()));
        assertSame(kind, NoticeKind.find(kind.id()), "ids are unique");
    }

    @Test
    void aKindOfANewerVersionIsNotFound() {
        assertNull(NoticeKind.find("event.not_known_yet"));
    }

    private static String kind(int index) {
        return "test." + (char) ('a' + index / 26) + (char) ('a' + index % 26);
    }
}
