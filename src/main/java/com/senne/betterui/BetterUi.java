package com.senne.betterui;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

@Mod(BetterUi.MOD_ID)
public final class BetterUi {
    public static final String MOD_ID = "betterui";

    public BetterUi(IEventBus modBus) {
        modBus.addListener(Network::register);
        NeoForge.EVENT_BUS.addListener(BetterUi::registerCommands);
        NeoForge.EVENT_BUS.addListener(ServerSettings::onServerStarting);
        NeoForge.EVENT_BUS.addListener(ServerSettings::onLoggedIn);
        NeoForge.EVENT_BUS.addListener(ModReminder::onPlayerTick);
    }

    private static void registerCommands(RegisterCommandsEvent event) {
        UiCommand.register(event.getDispatcher());
    }
}
