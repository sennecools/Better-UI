package com.senne.betterui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.logging.LogUtils;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;

/** Reads the running Better-RTP controller. Server thread only. */
final class RtpData {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();

    private RtpData() {
    }

    static JsonObject read(ServerPlayer p) throws ReflectiveOperationException {
        Class<?> type = Class.forName("com.betterrtp.mc.Controller");
        if (p == null) {
            throw new ReflectiveOperationException("Better-RTP needs a player");
        }
        Object controller = type.cast(controller(p));
        Class<?> destination = Class.forName("com.betterrtp.core.Destination");
        return section(controller, destination, p, p.serverLevel().dimension().location());
    }

    static JsonObject section(Object controller, Class<?> destination, ServerPlayer p, ResourceLocation dimension)
            throws ReflectiveOperationException {
        Class<?> type = controller.getClass();
        Object settings = type.getMethod("settings").invoke(controller);
        Object random = destination.getMethod("random").invoke(null);

        JsonObject json = new JsonObject();
        JsonArray dimensions = new JsonArray();
        // Better-RTP always searches the dimension the player is in, so that is the only one on offer.
        if (!(boolean) settings.getClass().getMethod("blocked", destination).invoke(settings, random)) {
            dimensions.add(dimension(dimension));
        }
        json.add("dimensions", dimensions);
        json.addProperty("cooldown", (int) type.getMethod("remaining", ServerPlayer.class).invoke(controller, p));
        json.add("randomPrice", randomPrice(controller, settings, destination, random));
        return json;
    }

    /** The amount Better-RTP would charge right now, or an empty object when that is unknown. */
    private static JsonObject randomPrice(Object controller, Object settings, Class<?> destination, Object random) {
        JsonObject json = new JsonObject();
        try {
            Object links = controller.getClass().getMethod("links").invoke(controller);
            // Mirrors Controller.start: without an economy every teleport is free, whatever the settings say.
            boolean economy = (boolean) links.getClass().getMethod("economy").invoke(links);
            long amount = economy ? (long) settings.getClass().getMethod("price", destination).invoke(settings, random) : 0;
            if (amount < 0) {
                throw new IllegalStateException("Better-RTP reports a negative price");
            }
            json.addProperty("amount", amount);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            if (REPORTED.add(unavailable.toString())) {
                LOGGER.warn("Better-UI could not read the random teleport price of Better-RTP", unavailable);
            }
        }
        return json;
    }

    // Better-RTP exposes no accessor; its /betterrtp command holds the only reachable supplier of the controller.
    private static Object controller(ServerPlayer p) throws ReflectiveOperationException {
        CommandNode<CommandSourceStack> node = p.server.getCommands().getDispatcher().getRoot().getChild("betterrtp");
        Command<CommandSourceStack> command = node == null ? null : node.getCommand();
        if (command == null) {
            throw new ReflectiveOperationException("Better-RTP has no /betterrtp command");
        }
        for (Field field : command.getClass().getDeclaredFields()) {
            if (Supplier.class.isAssignableFrom(field.getType())) {
                field.setAccessible(true);
                Object controller = ((Supplier<?>) field.get(command)).get();
                if (controller == null) {
                    throw new ReflectiveOperationException("Better-RTP is not running");
                }
                return controller;
            }
        }
        throw new NoSuchFieldException("The /betterrtp command holds no controller supplier");
    }

    private static JsonObject dimension(ResourceLocation id) {
        JsonObject json = new JsonObject();
        json.addProperty("name", Arrays.stream(id.getPath().split("[_/]+"))
                .filter(word -> !word.isEmpty())
                .map(word -> Character.toUpperCase(word.charAt(0)) + word.substring(1))
                .collect(Collectors.joining(" ")));
        json.addProperty("id", id.toString());
        return json;
    }
}
