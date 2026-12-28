package com.senne.betterui;

import org.jetbrains.annotations.Nullable;

/** The notices that a player can turn off, in the order of the page; an id must never be renamed or reused. */
enum NoticeKind {
    EVENT_POPUP("event.popup", Group.EVENTS),
    EVENT_BAR("event.bar", Group.EVENTS),
    EVENT_CHAT("event.chat", Group.EVENTS),
    EVENT_PROGRESS("event.progress", Group.EVENTS),
    EVENT_FIREWORKS("event.fireworks", Group.EVENTS),
    LEVEL_POPUP("level.popup", Group.LEVELS),
    LEVEL_EFFECTS("level.effects", Group.LEVELS),
    LEVEL_GAINS("level.gains", Group.LEVELS),
    LEVEL_UNLOCKS("level.unlocks", Group.LEVELS),
    LEVEL_PLAYER_MESSAGES("level.player_messages", Group.LEVELS),
    CHALLENGE_DONE("challenge.done", Group.LEVELS),
    CHALLENGE_BAR("challenge.bar", Group.LEVELS),
    SHOP_SALES("shop.sales", Group.SHOP),
    SHOP_ORDERS("shop.orders", Group.SHOP),
    INBOX_ITEMS("inbox.items", Group.SHOP),
    DAILY_REWARD_REMINDER("daily_reward.reminder", Group.SHOP),
    COINFLIP_INVITE("coinflip.invite", Group.SHOP),
    GAMES_INVITE("games.invite", Group.SHOP),
    TRADE_REQUEST("trade.request", Group.SHOP),
    LIMITS_USAGE("limits.usage", Group.OTHER),
    UI_UPDATES("ui.updates", Group.OTHER);

    enum Group {
        EVENTS, LEVELS, SHOP, OTHER
    }

    private final String id;
    private final Group group;

    NoticeKind(String id, Group group) {
        this.id = id;
        this.group = group;
    }

    String id() {
        return id;
    }

    Group group() {
        return group;
    }

    /** The kind with this id, or null when only a newer version knows it. */
    @Nullable
    static NoticeKind find(String id) {
        for (NoticeKind kind : values()) {
            if (kind.id.equals(id)) {
                return kind;
            }
        }
        return null;
    }
}
