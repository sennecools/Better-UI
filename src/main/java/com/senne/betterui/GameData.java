package com.senne.betterui;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** Reads what the server put on the items of the game menus; a missing or malformed field gives the default. */
final class GameData {
    private static final String KEY = "simpleeconomy_game";
    private static final String DECIMALS = "decimals";
    private static final int MAX_DECIMALS = 18;

    private GameData() {}

    static CompoundTag read(ItemStack stack) {
        CustomData data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
        return data.contains(KEY) ? data.copyTag().getCompound(KEY) : new CompoundTag();
    }

    static String string(CompoundTag tag, String key) {
        return tag.getString(key);
    }

    static long number(CompoundTag tag, String key) {
        return tag.getLong(key);
    }

    static boolean flag(CompoundTag tag, String key) {
        return tag.getBoolean(key);
    }

    static List<CompoundTag> list(CompoundTag tag, String key) {
        return tag.getList(key, Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast).toList();
    }

    static int[] ints(CompoundTag tag, String key) {
        return tag.getIntArray(key);
    }

    /** How many decimals the currency has: 0 when missing, -1 when the field makes no sense. */
    static int decimals(CompoundTag info) {
        if (!info.contains(DECIMALS)) {
            return 0;
        }
        long decimals = number(info, DECIMALS);
        return info.contains(DECIMALS, Tag.TAG_ANY_NUMERIC) && decimals >= 0 && decimals <= MAX_DECIMALS ? (int) decimals : -1;
    }

    /** An amount of the smallest coin as a number without the currency; empty when it is negative or the decimals are invalid. */
    static String amount(long units, int decimals) {
        if (units < 0 || decimals < 0 || decimals > MAX_DECIMALS) {
            return "";
        }
        BigDecimal value = BigDecimal.valueOf(units, decimals);
        boolean whole = value.stripTrailingZeros().scale() <= 0;
        return String.format(Locale.ROOT, "%,." + (whole ? 0 : decimals) + "f", value);
    }
}
