package com.senne.betterui;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Loads the emotes of the catalog a few at a time, so the picker opens with its pictures ready. */
@EventBusSubscriber(modid = "betterui", value = Dist.CLIENT)
final class EmotePreload {
    // Also the number of loader threads that only preload, apart from those for the images on screen.
    static final int MAX_LOADING = 2;
    // In a row, because offline every emote fails while a deleted one fails alone.
    static final int MAX_FAILURES = 3;
    private static final EmotePreload INSTANCE = new EmotePreload(ChatMedia::state, ChatMedia::preload);

    private final Function<String, ChatMedia.State> state;
    private final Consumer<String> loader;
    private final Set<String> loading = new HashSet<>();
    private List<String> urls = List.of();
    private int next;
    private int failures;

    EmotePreload(Function<String, ChatMedia.State> state, Consumer<String> loader) {
        this.state = state;
        this.loader = loader;
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        if (ChatConfig.discordEmotes()) {
            INSTANCE.tick(EmoteCatalog.urls(), ChatMedia.canPreload());
        }
    }

    @SubscribeEvent
    static void onLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
        INSTANCE.restart();
    }

    void restart() {
        next = 0;
        failures = 0;
    }

    void tick(List<String> catalog, boolean hasRoom) {
        if (!catalog.equals(urls)) {
            urls = catalog;
            restart();
        }
        loading.removeIf(this::finished);
        while (hasRoom && loading.size() < MAX_LOADING && failures < MAX_FAILURES && next < urls.size()) {
            String url = urls.get(next++);
            if (state.apply(url) == ChatMedia.State.MISSING) {
                loader.accept(url);
                loading.add(url);
            }
        }
    }

    private boolean finished(String url) {
        ChatMedia.State now = state.apply(url);
        if (now == ChatMedia.State.LOADING) {
            return false;
        }
        failures = now == ChatMedia.State.FAILED ? failures + 1 : 0;
        return true;
    }
}
