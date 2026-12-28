package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class GameDataTest {
    @BeforeAll
    static void start() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static CompoundTag tag(String snbt) throws CommandSyntaxException {
        return TagParser.parseTag(snbt);
    }

    private static ItemStack stack(String customData) throws CommandSyntaxException {
        ItemStack stack = new ItemStack(Items.GOLD_INGOT);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag(customData)));
        return stack;
    }

    private static void assertDefaults(CompoundTag tag, String key) {
        assertEquals("", GameData.string(tag, key));
        assertEquals(0, GameData.number(tag, key));
        assertFalse(GameData.flag(tag, key));
        assertEquals(List.of(), GameData.list(tag, key));
        assertArrayEquals(new int[0], GameData.ints(tag, key));
    }

    @Test
    void readsTheGameCompoundOnly() throws CommandSyntaxException {
        CompoundTag info = GameData.read(stack("{other:1,simpleeconomy_game:{v:1,game:'race',phase:'JOINING'}}"));
        assertEquals(tag("{v:1,game:'race',phase:'JOINING'}"), info);
    }

    @Test
    void anItemWithoutGameDataIsEmpty() throws CommandSyntaxException {
        assertTrue(GameData.read(ItemStack.EMPTY).isEmpty());
        assertTrue(GameData.read(new ItemStack(Items.GOLD_INGOT)).isEmpty());
        assertTrue(GameData.read(stack("{v:1,game:'race'}")).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "'race'", "[]", "[{v:1}]", "[I;1,2]", "{}"})
    void aBrokenGameTagIsEmpty(String value) throws CommandSyntaxException {
        assertTrue(GameData.read(stack("{simpleeconomy_game:" + value + "}")).isEmpty());
    }

    @Test
    void changingTheResultLeavesTheItemAlone() throws CommandSyntaxException {
        ItemStack stack = stack("{simpleeconomy_game:{pos:[I;0,250,500,999]}}");
        CompoundTag read = GameData.read(stack);
        GameData.ints(read, "pos")[0] = 1000;
        read.putString("act", "back");
        assertEquals(tag("{pos:[I;0,250,500,999]}"), GameData.read(stack));
    }

    @Test
    void readsEveryKindOfField() throws CommandSyntaxException {
        CompoundTag tag = tag("{act:'pick:2',pot:9000000000L,last:1b,win:0b,pos:[I;0,250,500,999],"
                + "top:[{name:'Jade',stake:100L},{name:'Moss',stake:50L}]}");
        assertEquals("pick:2", GameData.string(tag, "act"));
        assertEquals(9_000_000_000L, GameData.number(tag, "pot"));
        assertTrue(GameData.flag(tag, "last"));
        assertFalse(GameData.flag(tag, "win"));
        assertArrayEquals(new int[] {0, 250, 500, 999}, GameData.ints(tag, "pos"));
        List<CompoundTag> top = GameData.list(tag, "top");
        assertEquals(List.of("Jade", "Moss"), top.stream().map(row -> GameData.string(row, "name")).toList());
        assertEquals(List.of(100L, 50L), top.stream().map(row -> GameData.number(row, "stake")).toList());
    }

    @ParameterizedTest
    @CsvSource({"7b,7", "7s,7", "7,7", "7L,7", "-3,-3", "9223372036854775807L,9223372036854775807"})
    void aNumberMayHaveAnyWidth(String value, long expected) throws CommandSyntaxException {
        assertEquals(expected, GameData.number(tag("{n:" + value + "}"), "n"));
    }

    @Test
    void aMissingFieldGivesTheDefault() {
        assertDefaults(new CompoundTag(), "pot");
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{v:1}", "[]", "[1,2]", "['a']", "[[]]", "[B;1b]", "[L;1L]"})
    void aFieldOfAnotherTypeGivesTheDefault(String value) throws CommandSyntaxException {
        assertDefaults(tag("{field:" + value + "}"), "field");
    }

    @ParameterizedTest
    @CsvSource({"{},0", "{decimals:0},0", "{decimals:2},2", "{decimals:-1},-1", "{decimals:19},-1", "{decimals:4294967298L},-1", "{decimals:'2'},-1"})
    void decimalsAreCheckedOnce(String info, int expected) throws CommandSyntaxException {
        assertEquals(expected, GameData.decimals(tag(info)));
    }

    @ParameterizedTest
    @CsvSource({"10000,2,100", "10000,0,'10,000'", "120,2,1.20", "123456789,2,'1,234,567.89'", "0,2,0", "9223372036854775807,0,'9,223,372,036,854,775,807'",
            "-1,2,''", "100,-1,''", "100,19,''"})
    void amountsAreExact(long units, int decimals, String expected) {
        assertEquals(expected, GameData.amount(units, decimals));
    }

    @Test
    void textAndNumbersAreNotMixedUp() throws CommandSyntaxException {
        CompoundTag tag = tag("{text:'100',number:100}");
        assertEquals(0, GameData.number(tag, "text"));
        assertFalse(GameData.flag(tag, "text"));
        assertEquals("", GameData.string(tag, "number"));
        assertEquals(List.of(), GameData.list(tag, "number"));
        assertArrayEquals(new int[0], GameData.ints(tag, "number"));
    }
}
