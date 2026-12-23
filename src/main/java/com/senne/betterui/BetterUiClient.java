package com.senne.betterui;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

/** The client half of the mod, so a dedicated server never loads a screen class. */
@Mod(value = BetterUi.MOD_ID, dist = Dist.CLIENT)
public final class BetterUiClient {
    public BetterUiClient() {
        ModLoadingContext.get().registerExtensionPoint(IConfigScreenFactory.class,
                () -> (container, parent) -> new BetterUiConfigScreen(parent));
    }
}
