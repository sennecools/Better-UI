package com.senne.betterui;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

/** The notices that one player chose; quiet turns off all kinds but the exceptions, and leaves the choice as it was. */
record NoticeChoice(boolean quiet, Map<String, Boolean> chosen, Set<String> exceptions) {
    static final NoticeChoice DEFAULT = new NoticeChoice(false, Map.of(), Set.of());
    static final int MAX_ID_LENGTH = 32;
    static final int MAX_KINDS = 64;
    private static final Pattern ID = Pattern.compile("[a-z_]+\\.[a-z_]+");
    private static final String QUIET = "quiet";
    private static final String CHOSEN = "chosen";
    private static final String EXCEPTIONS = "exceptions";

    NoticeChoice {
        chosen = Map.copyOf(chosen);
        exceptions = quiet ? Set.copyOf(exceptions) : Set.of();
    }

    static boolean isKind(String id) {
        return id.length() <= MAX_ID_LENGTH && ID.matcher(id).matches();
    }

    /** The fallback counts for a kind that the player never chose, and for an id that no switch can turn on again. */
    boolean wants(String kind, boolean fallback) {
        return quiet && isKind(kind) ? exceptions.contains(kind) : chosen.getOrDefault(kind, fallback);
    }

    /** Unchanged when the id is not valid or there is no room for another kind. */
    NoticeChoice with(String kind, boolean on) {
        if (!isKind(kind)) {
            return this;
        }
        if (quiet) {
            Set<String> next = new HashSet<>(exceptions);
            if (on) {
                next.add(kind);
            } else {
                next.remove(kind);
            }
            return next.size() > MAX_KINDS ? this : new NoticeChoice(true, chosen, next);
        }
        Map<String, Boolean> next = new HashMap<>(chosen);
        next.put(kind, on);
        return next.size() > MAX_KINDS ? this : new NoticeChoice(false, next, Set.of());
    }

    /** Starts without exceptions, but a repeated request keeps them. */
    NoticeChoice withQuiet(boolean next) {
        return next == quiet ? this : new NoticeChoice(next, chosen, Set.of());
    }

    /** Skips everything that is not valid, because other mods and tools can edit the player data. */
    static NoticeChoice load(CompoundTag tag) {
        CompoundTag saved = tag.getCompound(CHOSEN);
        Map<String, Boolean> chosen = saved.getAllKeys().stream()
                .filter(kind -> isKind(kind) && saved.contains(kind, Tag.TAG_BYTE))
                .sorted()
                .limit(MAX_KINDS)
                .collect(Collectors.toMap(kind -> kind, saved::getBoolean));
        Set<String> exceptions = tag.getList(EXCEPTIONS, Tag.TAG_STRING).stream()
                .map(Tag::getAsString)
                .filter(NoticeChoice::isKind)
                .distinct()
                .sorted()
                .limit(MAX_KINDS)
                .collect(Collectors.toSet());
        return new NoticeChoice(tag.getBoolean(QUIET), chosen, exceptions);
    }

    CompoundTag save() {
        CompoundTag kinds = new CompoundTag();
        chosen.forEach(kinds::putBoolean);
        ListTag kept = new ListTag();
        exceptions.forEach(kind -> kept.add(StringTag.valueOf(kind)));
        CompoundTag tag = new CompoundTag();
        tag.putBoolean(QUIET, quiet);
        tag.put(CHOSEN, kinds);
        tag.put(EXCEPTIONS, kept);
        return tag;
    }
}
