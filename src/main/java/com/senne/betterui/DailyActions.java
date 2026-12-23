package com.senne.betterui;

import com.mojang.brigadier.tree.CommandNode;
import com.mojang.logging.LogUtils;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.apache.commons.lang3.reflect.MethodUtils;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

/** Acts on Better-Leveling daily challenges; that mod decides eligibility and price. Server thread only. */
final class DailyActions {
    static final String CHANGED = "That challenge has changed. Try again.";
    static final String FINISHED = "That challenge is already finished.";
    static final String NONE_LEFT = "You have no rerolls left today.";
    static final String PRICE_CHANGED = "The reroll price has changed. Check it and try again.";
    static final String IN_PROGRESS = "That reroll is already in progress.";
    static final String REROLLED = "Challenge rerolled";
    static final String NOT_REROLLED = "The challenge was not rerolled.";
    private static final Logger LOGGER = LogUtils.getLogger();
    // Older Better-Leveling versions do not reject a second reroll that was sent before the first one finished.
    private static final Set<Reroll> PENDING = new HashSet<>();

    private record Reroll(UUID player, String id) {
    }

    private DailyActions() {
    }

    /** Changes with every reroll of the day, so a late click can never act on a replacement challenge. */
    static String challengeId(Object day, Object assignment) throws ReflectiveOperationException {
        return call(day, "day") + ":" + call(assignment, "slot") + ":" + call(day, "rerollsUsed");
    }

    static void track(ServerPlayer player, String id) throws ReflectiveOperationException {
        Object context = context(player);
        if (context != null) {
            track(context, player.getUUID(), id, reply(player));
        }
    }

    static void track(Object context, UUID player, String id, Consumer<Component> reply)
            throws ReflectiveOperationException {
        Object day = today(context, player);
        Object assignment = find(day, id);
        if (assignment == null) {
            reply.accept(red(CHANGED));
            return;
        }
        Object tracker = call(context, "challengeTracker");
        int slot = (int) call(assignment, "slot");
        if (call(tracker, "tracked", player).equals(OptionalInt.of(slot))) {
            call(tracker, "untrack", player);
        } else if (finished(day, assignment)) {
            reply.accept(red(FINISHED));
        } else {
            call(tracker, "track", player, slot);
        }
    }

    static void reroll(ServerPlayer player, String offer) throws ReflectiveOperationException {
        Object context = context(player);
        if (context != null) {
            reroll(context, player.getUUID(), offer, reply(player));
        }
    }

    /** The offer is the challenge id, a space and the price that the player saw, in minor units. */
    static void reroll(Object context, UUID player, String offer, Consumer<Component> reply)
            throws ReflectiveOperationException {
        int space = offer.indexOf(' ');
        String id = space < 0 ? offer : offer.substring(0, space);
        Object day = today(context, player);
        Object assignment = find(day, id);
        if (assignment == null) {
            reply.accept(red(CHANGED));
            return;
        }
        // Better-Leveling charges its current price, which a config reload can change after the player saw the offer.
        Long price = LevelData.rerollPrice(context, day);
        if (price == null) {
            reply.accept(red(NONE_LEFT));
            return;
        }
        if (!offer.equals(id + ' ' + price)) {
            reply.accept(red(PRICE_CHANGED));
            return;
        }
        Reroll reroll = new Reroll(player, id);
        if (!PENDING.add(reroll)) {
            reply.accept(red(IN_PROGRESS));
            return;
        }
        CompletableFuture<?> result;
        try {
            result = (CompletableFuture<?>) call(call(context, "leveling"), "rerollDaily", player,
                    call(assignment, "slot"));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            PENDING.remove(reroll);
            throw unavailable;
        }
        result.whenComplete((outcome, error) -> {
            PENDING.remove(reroll);
            reply.accept(describe(player, outcome, error));
        });
    }

    private static Component describe(UUID player, @Nullable Object outcome, @Nullable Throwable error) {
        if (error != null) {
            LOGGER.error("Daily reroll failed for {}", player, error);
            return red(NOT_REROLLED);
        }
        Enum<?> result = (Enum<?>) outcome;
        if (result.name().equals("SUCCESS")) {
            return Component.literal(REROLLED).withStyle(ChatFormatting.GREEN);
        }
        try {
            return red((String) Class.forName("com.betterleveling.ui.ResultMessages")
                    .getMethod("describe", result.getDeclaringClass()).invoke(null, result));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError incompatible) {
            LOGGER.error("Could not describe the Better-Leveling result {}", result, incompatible);
            return red(NOT_REROLLED);
        }
    }

    /** The running Better-Leveling, or null after telling the player why it cannot be used. */
    @Nullable
    private static Object context(ServerPlayer player) throws ReflectiveOperationException {
        CommandNode<CommandSourceStack> dailies = player.server.getCommands().getDispatcher().getRoot().getChild("dailies");
        // The command carries the same permission as the Better-Leveling menu that offers these actions.
        if (dailies == null || !dailies.canUse(player.createCommandSourceStack())) {
            player.sendSystemMessage(red("You do not have permission to use daily challenges."));
            return null;
        }
        Optional<?> context = (Optional<?>) Class.forName("com.betterleveling.bridge.ServerContextHolder")
                .getMethod("current").invoke(null);
        if (context.isEmpty()) {
            player.sendSystemMessage(red("Daily challenges are not ready yet."));
            return null;
        }
        return context.get();
    }

    @Nullable
    private static Object today(Object context, UUID player) throws ReflectiveOperationException {
        Object snapshot = ((Optional<?>) call(call(context, "leveling"), "snapshot", player)).orElse(null);
        return snapshot == null ? null : ((Optional<?>) call(snapshot, "today")).orElse(null);
    }

    @Nullable
    private static Object find(@Nullable Object day, String id) throws ReflectiveOperationException {
        if (day == null) {
            return null;
        }
        for (Object assignment : (List<?>) call(day, "assignments")) {
            if (challengeId(day, assignment).equals(id)) {
                return assignment;
            }
        }
        return null;
    }

    private static boolean finished(Object day, Object assignment) throws ReflectiveOperationException {
        if ((boolean) call(assignment, "completed")) {
            return true;
        }
        if (!(boolean) call(assignment, "bonus")) {
            return false;
        }
        // The first completed bonus closes the other choices, which can never progress again.
        for (Object other : (List<?>) call(day, "assignments")) {
            if ((boolean) call(other, "bonus") && (boolean) call(other, "completed")) {
                return true;
            }
        }
        return false;
    }

    private static Consumer<Component> reply(ServerPlayer player) {
        return message -> {
            if (!player.hasDisconnected()) {
                player.sendSystemMessage(message);
            }
        };
    }

    private static Component red(String text) {
        return Component.literal(text).withStyle(ChatFormatting.RED);
    }

    private static Object call(Object target, String name, Object... args) throws ReflectiveOperationException {
        return MethodUtils.invokeMethod(target, true, name, args);
    }
}
