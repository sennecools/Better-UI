package com.senne.betterui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.tree.CommandNode;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** Reads the running Better-RTP controller. Server thread only. */
final class RtpData {
    private RtpData() {
    }

    static JsonObject read(ServerPlayer p) throws ReflectiveOperationException {
        Class<?> type = Class.forName("com.betterrtp.mc.Controller");
        if (p == null) {
            throw new ReflectiveOperationException("Better-RTP needs a player");
        }
        Object controller = type.cast(controller(p));

        JsonObject json = new JsonObject();
        JsonArray dimensions = new JsonArray();
        // Better-RTP always searches the dimension the player is in, so that is the only one on offer.
        if (randomAllowed(type.getMethod("settings").invoke(controller))) {
            dimensions.add(dimension(p.serverLevel().dimension().location()));
        }
        json.add("dimensions", dimensions);
        json.addProperty("cooldown", (int) type.getMethod("remaining", ServerPlayer.class).invoke(controller, p));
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

    private static boolean randomAllowed(Object settings) throws ReflectiveOperationException {
        Class<?> destination = Class.forName("com.betterrtp.core.Destination");
        Object random = destination.getMethod("random").invoke(null);
        return !(boolean) settings.getClass().getMethod("blocked", destination).invoke(settings, random);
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
