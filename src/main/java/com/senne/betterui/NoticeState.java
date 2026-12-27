package com.senne.betterui;

import com.google.gson.JsonObject;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/** What the current server last said about the notices; without kinds it cannot turn off any. */
record NoticeState(boolean quiet, Map<NoticeKind, Boolean> kinds) {
    static final NoticeState NONE = new NoticeState(false, Map.of());

    NoticeState {
        Map<NoticeKind, Boolean> ordered = new EnumMap<>(NoticeKind.class);
        ordered.putAll(kinds);
        kinds = Collections.unmodifiableMap(ordered);
    }

    /** Reads only the kinds that this version knows, and skips every value that is not true or false. */
    static NoticeState parse(JsonObject snapshot) {
        JsonObject section = HubData.section(snapshot, "notices");
        JsonObject sent = HubData.section(section, "kinds");
        Map<NoticeKind, Boolean> kinds = new EnumMap<>(NoticeKind.class);
        for (NoticeKind kind : NoticeKind.values()) {
            switch (HubData.string(sent, kind.id())) {
                case "true" -> kinds.put(kind, true);
                case "false" -> kinds.put(kind, false);
                default -> { }
            }
        }
        return new NoticeState(HubData.string(section, "quiet").equals("true"), kinds);
    }

    /** A kind that the server does not offer is always on. */
    boolean on(NoticeKind kind) {
        return kinds.getOrDefault(kind, true);
    }

    /** The expected state after a click, until the server answers. */
    NoticeState with(NoticeKind kind, boolean on) {
        if (!kinds.containsKey(kind)) {
            return this;
        }
        Map<NoticeKind, Boolean> next = new EnumMap<>(kinds);
        next.put(kind, on);
        return new NoticeState(quiet, next);
    }

    /** Leaves the kinds as they are, because only the server knows the earlier choice. */
    NoticeState withQuiet(boolean next) {
        return new NoticeState(next, kinds);
    }
}
