package com.senne.betterui;

import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.client.GuiMessage;

/** Fades and slides new chat messages in; lines that are laid out again keep the timing of their message. */
public final class ChatAnimation {
    static final int MILLIS = 180;
    // The left margin of the chat, so sliding text never starts outside the screen.
    static final int SLIDE = 4;

    // By identity, because a repeated message is an equal record.
    private final Map<Record, Long> arrivals = new IdentityHashMap<>();
    private long now;
    private boolean focused;

    /** Starts the animation of a message; one that never arrives here is history and shows at once. */
    public void arrive(GuiMessage message, long now) {
        arrivals.values().removeIf(arrival -> now - arrival >= MILLIS);
        if (ChatConfig.chatAnimations()) {
            arrivals.put(message, now);
        }
    }

    public void follow(GuiMessage.Line line, GuiMessage message) {
        Long arrival = arrivals.get(message);
        if (arrival != null) {
            arrivals.put(line, arrival);
        }
    }

    /** Sets the time for a whole frame, so the slices of one image never drift apart; switched off, everything is in place at once. */
    public void frame(long now, boolean focused) {
        if (!ChatConfig.chatAnimations()) {
            arrivals.clear();
        }
        this.now = now;
        this.focused = focused;
    }

    /** The opacity of a line, from 0 to 1. */
    public float opacity(GuiMessage.Line line) {
        Long arrival = arrivals.get(line);
        return arrival == null ? 1 : ChatPreview.ease((now - arrival) / (float) MILLIS);
    }

    /** How far the text of a line is from its place; none in focused chat, where it has to match its click positions. */
    public float offset(GuiMessage.Line line) {
        return focused ? 0 : SLIDE * (opacity(line) - 1);
    }
}
