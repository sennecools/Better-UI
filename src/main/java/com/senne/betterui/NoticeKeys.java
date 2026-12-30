package com.senne.betterui;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.IKeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/** The keys that answer the invitation on top; a press they use never reaches the rest of the game. */
@EventBusSubscriber(modid = "betterui", value = Dist.CLIENT)
public final class NoticeKeys {
    // Inactive without an invitation, because an active binding with a modifier hides the same key without one.
    private static final IKeyConflictContext INVITED = new IKeyConflictContext() {
        @Override
        public boolean isActive() {
            return card() != null;
        }

        @Override
        public boolean conflicts(IKeyConflictContext other) {
            return other == this || other == KeyConflictContext.IN_GAME;
        }
    };
    static final KeyMapping ACCEPT = mapping("key.betterui.notice_accept", InputConstants.KEY_Y);
    static final KeyMapping DECLINE = mapping("key.betterui.notice_decline", InputConstants.KEY_N);
    private static final Claims CLAIMS = new Claims();
    private static boolean textClaimed;

    /** The keys whose press was used here, so their repeats and release are kept from the game as well. */
    static final class Claims {
        private final Set<InputConstants.Key> held = new HashSet<>();

        boolean take(InputConstants.Key key, int action, BooleanSupplier answer) {
            return switch (action) {
                case GLFW.GLFW_PRESS -> {
                    held.remove(key);
                    yield answer.getAsBoolean() && held.add(key);
                }
                case GLFW.GLFW_REPEAT -> held.contains(key);
                default -> held.remove(key);
            };
        }
    }

    private NoticeKeys() {
    }

    private static KeyMapping mapping(String name, int key) {
        return new KeyMapping(name, INVITED, InputConstants.Type.KEYSYM, key, "key.categories.betterui");
    }

    @SubscribeEvent
    static void register(RegisterKeyMappingsEvent event) {
        event.register(ACCEPT);
        event.register(DECLINE);
    }

    static String acceptLabel() {
        return ACCEPT.getTranslatedKeyMessage().getString();
    }

    static String declineLabel() {
        return DECLINE.getTranslatedKeyMessage().getString();
    }

    /** Whether this key event is used here and must not reach the game. */
    public static boolean key(long window, int key, int scanCode, int action) {
        Minecraft minecraft = Minecraft.getInstance();
        if (window != minecraft.getWindow().getWindow()) {
            return false;
        }
        boolean debugCombination = key != InputConstants.KEY_F3 && InputConstants.isKeyDown(window, InputConstants.KEY_F3);
        boolean taken = take(InputConstants.getKey(key, scanCode), action, !debugCombination);
        textClaimed = taken && action != GLFW.GLFW_RELEASE;
        return taken;
    }

    /** Whether typed text belongs to a key event that was used here. */
    public static boolean text() {
        return textClaimed;
    }

    /** The same as {@link #key} for a mouse button. */
    public static boolean mouse(long window, int button, int action) {
        Minecraft minecraft = Minecraft.getInstance();
        return window == minecraft.getWindow().getWindow()
                && take(InputConstants.Type.MOUSE.getOrCreate(button), action, minecraft.mouseHandler.isMouseGrabbed());
    }

    private static boolean take(InputConstants.Key key, int action, boolean allowed) {
        boolean taken = CLAIMS.take(key, action, () -> allowed && answer(key));
        if (taken && action == GLFW.GLFW_RELEASE) {
            // Closing a menu marks every key that is still held as down, also one that was used here.
            KeyMapping.set(key, false);
        }
        return taken;
    }

    private static boolean answer(InputConstants.Key key) {
        KeyMapping pressed = pick(ACCEPT, DECLINE, mapping -> mapping.isActiveAndMatches(key));
        NoticeQueue.Card card = card();
        if (pressed == null || card == null) {
            return false;
        }
        String command = command(card.kind(), card.requestId(), pressed == ACCEPT);
        if (command == null) {
            return false;
        }
        Minecraft.getInstance().player.connection.sendCommand(command);
        NoticeOverlay.dismiss(card);
        return true;
    }

    @Nullable
    private static NoticeQueue.Card card() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.player == null || minecraft.screen != null || minecraft.getOverlay() != null
                ? null : NoticeOverlay.actionable();
    }

    /** The binding with a modifier wins from the same key without one; two equal bindings only open the review. */
    @Nullable
    static KeyMapping pick(KeyMapping accept, KeyMapping decline, Predicate<KeyMapping> matches) {
        if (!matches.test(decline)) {
            return matches.test(accept) ? accept : null;
        }
        boolean declineIsCloser = decline.getKeyModifier() != KeyModifier.NONE && accept.getKeyModifier() == KeyModifier.NONE;
        return matches.test(accept) && !declineIsCloser ? accept : decline;
    }

    /** Accepting only opens the confirm screen of the server; null for a notice that asks nothing. */
    @Nullable
    static String command(NoticeKind kind, @Nullable UUID request, boolean accept) {
        if (request == null) {
            return null;
        }
        String root = switch (kind) {
            case TRADE_REQUEST, GAMES_INVITE -> "requests";
            case COINFLIP_INVITE -> "coinflip";
            default -> null;
        };
        return root == null ? null : root + (accept ? " review " : " decline ") + request;
    }
}
