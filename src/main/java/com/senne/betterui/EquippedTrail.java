package com.senne.betterui;

import org.jetbrains.annotations.Nullable;

final class EquippedTrail {
    private static String latest = "";
    private static boolean newerThanSnapshot;
    private static boolean disabled;

    private EquippedTrail() {
    }

    /** The particle id the wardrobe shows as equipped, or empty when it shows that no trail is. */
    static void observe(String id) {
        latest = id;
        newerThanSnapshot = true;
    }

    /** The particle id to show, or empty for none. A trail equipped since the last snapshot replaces the given one. */
    static String current(@Nullable String snapshotId) {
        if (disabled) {
            return "";
        }
        return newerThanSnapshot || snapshotId == null || snapshotId.isEmpty() ? latest : snapshotId;
    }

    /** Servers that do not report trails leave {@code enabled} null, which keeps what the wardrobe showed. */
    static void snapshot(@Nullable Boolean enabled, String id) {
        if (enabled == null) {
            return;
        }
        latest = id;
        newerThanSnapshot = false;
        disabled = !enabled;
    }

    static void clear() {
        latest = "";
        newerThanSnapshot = false;
        disabled = false;
    }
}
