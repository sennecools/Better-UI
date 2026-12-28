package com.senne.betterui;

import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

@Mod(BetterUi.MOD_ID)
public final class BetterUi {
    public static final String MOD_ID = "betterui";

    public BetterUi(IEventBus modBus) {
        modBus.addListener(Network::register);
        NeoForge.EVENT_BUS.addListener(BetterUi::registerCommands);
        // Last, so a mod that blocks the command also blocks the page.
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, UiCommand::onCommand);
        NeoForge.EVENT_BUS.addListener(ServerSettings::onServerStarting);
        NeoForge.EVENT_BUS.addListener(ServerSettings::onLoggedIn);
        NeoForge.EVENT_BUS.addListener(ModReminder::onPlayerTick);
    }

    static String version() {
        return ModList.get().getModContainerById(MOD_ID).orElseThrow().getModInfo().getVersion().toString();
    }

    private static void registerCommands(RegisterCommandsEvent event) {
        UiCommand.register(event.getDispatcher());
    }
}
