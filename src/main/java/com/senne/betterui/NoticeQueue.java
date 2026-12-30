package com.senne.betterui;

import com.google.gson.JsonObject;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import java.util.function.ToIntFunction;
import org.jetbrains.annotations.Nullable;

/** The notices of the top right corner: at most three at once, the others wait for their turn. */
final class NoticeQueue {
    static final int MAX_VISIBLE = 3;
    static final int MAX_WAITING = 30;
    static final long LIFE_MILLIS = 6000;
    static final long SLIDE_IN_MILLIS = 450;
    static final long SLIDE_OUT_MILLIS = 400;
    private static final int GOLD = 0xFFFFB938;
    private static final int GREEN = 0xFF5FE07A;
    private static final int CYAN = 0xFF5CE1FF;

    /** What one notice says; {@code item} is the SNBT of a stack and {@code head} a player, both only for the picture. */
    record Card(NoticeKind kind, String text, @Nullable String money, @Nullable String hint, @Nullable String item,
            @Nullable UUID head, @Nullable UUID requestId, NoticeDetails details) {
        Card(NoticeKind kind, String text, @Nullable String money, @Nullable String hint, @Nullable String item,
                @Nullable UUID head) {
            this(kind, text, money, hint, item, head, null);
        }

        Card(NoticeKind kind, String text, @Nullable String money, @Nullable String hint, @Nullable String item,
                @Nullable UUID head, @Nullable UUID requestId) {
            this(kind, text, money, hint, item, head, requestId, NoticeDetails.NONE);
        }

        /** Null when there is no text to show. */
        @Nullable
        static Card read(NoticeKind kind, JsonObject data) {
            String text = NoticeDetails.string(data, "text");
            if (text == null) {
                return null;
            }
            return new Card(kind, text, NoticeDetails.string(data, "money"), NoticeDetails.string(data, "hint"),
                    NoticeDetails.string(data, "item"), uuid(NoticeDetails.string(data, "head")),
                    uuid(NoticeDetails.string(data, "requestId")), NoticeDetails.read(data));
        }

        /** Equal apart from the moment the server sent it. */
        boolean sameNews(Card other) {
            return equals(new Card(other.kind, other.text, other.money, other.hint, other.item, other.head,
                    other.requestId, other.details.withSentAt(details.sentAt())));
        }

        /** Whether the time to answer is over, {@code elapsed} after receipt; never without both server times. */
        boolean expired(long elapsed) {
            return details.expiresAt() >= 0 && details.sentAt() >= 0
                    && elapsed >= details.expiresAt() - details.sentAt();
        }

        boolean invitation() {
            return switch (kind) {
                case TRADE_REQUEST, COINFLIP_INVITE, GAMES_INVITE -> true;
                default -> false;
            };
        }

        String title() {
            return switch (kind) {
                case SHOP_SALES -> "Sold";
                case SHOP_ORDERS -> "Buy order filled";
                case INBOX_ITEMS -> "New in your inbox";
                case DAILY_REWARD_REMINDER -> "Daily reward ready";
                case TRADE_REQUEST -> "Trade request";
                case COINFLIP_INVITE -> "Coinflip invite";
                case GAMES_INVITE -> "Game invite";
                default -> "News";
            };
        }

        int accent() {
            return switch (kind) {
                case SHOP_SALES, SHOP_ORDERS, INBOX_ITEMS -> GREEN;
                case DAILY_REWARD_REMINDER -> GOLD;
                default -> CYAN;
            };
        }

        /** The picture when the server names neither an item nor a player. */
        String picture() {
            return item != null ? item : "{count:1,id:\"minecraft:" + switch (kind) {
                case SHOP_SALES, SHOP_ORDERS -> "emerald";
                case INBOX_ITEMS -> "chest";
                case DAILY_REWARD_REMINDER -> "clock";
                default -> "paper";
            } + "\"}";
        }

        @Nullable
        private static UUID uuid(@Nullable String id) {
            try {
                return id == null ? null : UUID.fromString(id);
            } catch (IllegalArgumentException broken) {
                return null;
            }
        }
    }

    /** A notice with its time since receipt, its time on screen and how far its turn is. */
    static final class Entry {
        final Card card;
        private final long received;
        private long seen;
        private long age;
        private boolean visible;
        private boolean dismissed;

        private Entry(Card card, long received) {
            this.card = card;
            this.received = received;
        }

        boolean dismissed() {
            return dismissed;
        }

        long age() {
            return age;
        }

        /** How long it has been on screen; unlike {@link #age} it never goes back, so animations run once. */
        long seen() {
            return seen;
        }

        /** Time since receipt, also while it waited or a menu was open. */
        long elapsed(long now) {
            return now - received;
        }

        /** Whether keys may answer it now, when it is on screen. */
        boolean answerable(long now) {
            return !dismissed && card.requestId() != null && card.invitation() && !card.expired(elapsed(now));
        }

        /** How far it is still outside the screen, from 1 when it comes or goes to 0 while it stays. */
        float outside() {
            float coming = 1 - Math.clamp(age / (float) SLIDE_IN_MILLIS, 0, 1);
            float going = Math.clamp((age - LIFE_MILLIS + SLIDE_OUT_MILLIS) / (float) SLIDE_OUT_MILLIS, 0, 1);
            return Math.max(coming * coming * coming, going * going);
        }
    }

    private final List<Entry> shown = new ArrayList<>();
    private final Deque<Entry> waiting = new ArrayDeque<>();

    /** The same news again only keeps the notice that already says it. */
    void add(Card card, long now) {
        for (Entry entry : shown) {
            if (!entry.dismissed && entry.card.sameNews(card)) {
                entry.age = Math.min(entry.age, SLIDE_IN_MILLIS);
                return;
            }
        }
        if (waiting.stream().anyMatch(entry -> entry.card.sameNews(card))) {
            return;
        }
        waiting.add(new Entry(card, now));
        if (waiting.size() > MAX_WAITING) {
            waiting.removeFirst();
        }
    }

    /**
     * Gives the notices of the last frame {@code millis} more and returns the ones that fit in {@code room} from the top;
     * the others keep their whole turn, also the ones behind a menu.
     */
    List<Entry> advance(long millis, int room, int gap, ToIntFunction<Card> height) {
        for (Entry entry : shown) {
            if (entry.visible) {
                entry.seen += millis;
                entry.age += millis;
            }
        }
        shown.removeIf(entry -> entry.age >= LIFE_MILLIS || entry.dismissed && !entry.visible);
        while (shown.size() < MAX_VISIBLE && !waiting.isEmpty()) {
            shown.add(waiting.removeFirst());
        }
        int bottom = -gap;
        List<Entry> fitting = new ArrayList<>();
        for (Entry entry : shown) {
            bottom += gap + height.applyAsInt(entry.card);
            entry.visible = bottom <= room;
            if (entry.visible) {
                fitting.add(entry);
            }
        }
        return fitting;
    }

    /** Sends this notice off at once; a second call does nothing. */
    void dismiss(Card card) {
        waiting.removeIf(entry -> entry.card.equals(card));
        for (Entry entry : shown) {
            if (!entry.dismissed && entry.card.equals(card)) {
                entry.dismissed = true;
                entry.age = Math.max(entry.age, LIFE_MILLIS - SLIDE_OUT_MILLIS);
                return;
            }
        }
    }

    List<Entry> shown() {
        return shown;
    }

    void clear() {
        shown.clear();
        waiting.clear();
    }
}
