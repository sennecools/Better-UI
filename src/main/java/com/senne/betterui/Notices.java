package com.senne.betterui;

import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.UnaryOperator;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.slf4j.Logger;

/** Keeps the notices that players turned off. Our other mods call this by reflection, so signatures must not change. Server thread only. */
public final class Notices {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String SAVED = "betterui_notices";
    // Each has a public static Map<String, Boolean> notices(ServerPlayer) with only the kinds that its version obeys.
    private static final List<String> SOURCES = List.of(
            "com.betterevents.NoticePreferences",
            "com.betterleveling.presentation.NoticePreferences",
            "com.simpleeconomy.command.NoticePreferences",
            "com.betterlimits.mc.NoticePreferences");
    private static final LagData.ClassSource LIVE = name -> Class.forName(name);
    // Snapshots repeat while the screen is open, so each distinct failure is logged only once.
    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();

    private Notices() {
    }

    /** Whether the player wants this kind; the fallback counts until they choose, and always for a kind without a switch here. */
    public static boolean wants(ServerPlayer player, String kind, boolean fallback) {
        return NoticeKind.find(kind) == null ? fallback : choice(player).wants(kind, fallback);
    }

    /**
     * Shows a notice with the JSON object in the mod of the player. False when the mod cannot draw it or the player turned the
     * kind off, so a caller checks {@link #wants} before it sends its vanilla version instead.
     */
    public static boolean show(ServerPlayer player, String kind, String json) {
        if (NoticeKind.find(kind) == null || !wants(player, kind, true)) {
            return false;
        }
        if (json.length() > Network.MAX_NOTICE_LENGTH || NoticeHandlers.parse(json) == null) {
            LOGGER.warn("Not sending a {} notice: it is not a JSON object of at most {} characters", kind, Network.MAX_NOTICE_LENGTH);
            return false;
        }
        return Network.sendNotice(player, kind, json);
    }

    /** Saves a choice for this kind; a kind that this version does not know is ignored. */
    public static void set(ServerPlayer player, String kind, boolean on) {
        if (NoticeKind.find(kind) != null) {
            change(player, choice -> choice.with(kind, on));
        }
    }

    /** Turns all kinds off for now, or brings the earlier choice back. */
    static void setQuiet(ServerPlayer player, boolean quiet) {
        change(player, choice -> choice.withQuiet(quiet));
    }

    /** Every known kind that this server can send, with whether this player gets it now. */
    static Map<String, Boolean> kinds(ServerPlayer player) {
        return kinds(player, LIVE);
    }

    static Map<String, Boolean> kinds(ServerPlayer player, LagData.ClassSource classes) {
        Map<String, Boolean> kinds = new LinkedHashMap<>();
        kinds.put(NoticeKind.UI_UPDATES.id(), wants(player, NoticeKind.UI_UPDATES.id(), true));
        for (String source : SOURCES) {
            try {
                Object answer = classes.find(source).getMethod("notices", ServerPlayer.class).invoke(null, player);
                if (!(answer instanceof Map<?, ?> states)) {
                    throw new ReflectiveOperationException(source + " did not return a map");
                }
                states.forEach((kind, on) -> add(kinds, kind, on));
            } catch (ClassNotFoundException absent) {
                // Normal: the mod is not installed, or its version has no switches yet.
            } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
                if (REPORTED.add(source + ' ' + unavailable)) {
                    LOGGER.warn("Could not read the notices of {}", source, unavailable);
                }
            }
        }
        return kinds;
    }

    private static void add(Map<String, Boolean> kinds, Object kind, Object on) {
        if (kind instanceof String id && NoticeKind.find(id) != null && on instanceof Boolean state) {
            kinds.putIfAbsent(id, state);
        }
    }

    /** The section for the options page. */
    static JsonObject read(ServerPlayer player) {
        JsonObject kinds = new JsonObject();
        kinds(player).forEach(kinds::addProperty);
        JsonObject notices = new JsonObject();
        notices.addProperty("quiet", choice(player).quiet());
        notices.add("kinds", kinds);
        return notices;
    }

    // An absent compound is a new detached one, so reading never adds anything to the player data.
    private static NoticeChoice choice(ServerPlayer player) {
        return NoticeChoice.load(player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound(SAVED));
    }

    private static void change(ServerPlayer player, UnaryOperator<NoticeChoice> change) {
        NoticeChoice current = choice(player);
        NoticeChoice next = change.apply(current);
        if (next.equals(current)) {
            return;
        }
        // This part of the player data also survives a death.
        CompoundTag persisted = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        if (next.equals(NoticeChoice.DEFAULT)) {
            persisted.remove(SAVED);
        } else {
            persisted.put(SAVED, next.save());
        }
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
    }
}
