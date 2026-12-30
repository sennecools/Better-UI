package com.senne.betterui;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/** The notices of the top right corner: at most three at once, the others wait for their turn. */
final class NoticeQueue {
    static final int MAX_VISIBLE = 3;
    static final int MAX_WAITING = 30;
    static final long LIFE_MILLIS = 6000;
    static final long SLIDE_MILLIS = 250;
    private static final int GOLD = 0xFFFFB938;
    private static final int GREEN = 0xFF5FE07A;
    private static final int CYAN = 0xFF5CE1FF;

    /** What one notice says; {@code item} is the SNBT of a stack and {@code head} a player, both only for the picture. */
    record Card(NoticeKind kind, String text, @Nullable String money, @Nullable String hint, @Nullable String item,
            @Nullable UUID head) {
        /** Null when there is no text to show. */
        @Nullable
        static Card read(NoticeKind kind, JsonObject data) {
            String text = string(data, "text");
            if (text == null) {
                return null;
            }
            return new Card(kind, text, string(data, "money"), string(data, "hint"), string(data, "item"),
                    player(string(data, "head")));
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
        private static String string(JsonObject data, String name) {
            JsonElement value = data.get(name);
            if (value == null || !value.isJsonPrimitive()) {
                return null;
            }
            String text = value.getAsString().strip();
            return text.isEmpty() ? null : text;
        }

        @Nullable
        private static UUID player(@Nullable String id) {
            try {
                return id == null ? null : UUID.fromString(id);
            } catch (IllegalArgumentException broken) {
                return null;
            }
        }
    }

    /** A notice on screen and how long it has been there. */
    static final class Entry {
        final Card card;
        private long age;

        private Entry(Card card) {
            this.card = card;
        }

        long age() {
            return age;
        }

        /** How far it is still outside the screen, from 1 when it comes or goes to 0 while it stays. */
        float outside() {
            float inside = Math.clamp(Math.min(age, LIFE_MILLIS - age) / (float) SLIDE_MILLIS, 0, 1);
            float left = 1 - inside;
            return left * left * left;
        }
    }

    private final List<Entry> shown = new ArrayList<>();
    private final Deque<Card> waiting = new ArrayDeque<>();

    /** The same news again only keeps the notice that already says it. */
    void add(Card card) {
        for (Entry entry : shown) {
            if (entry.card.equals(card)) {
                entry.age = Math.min(entry.age, SLIDE_MILLIS);
                return;
            }
        }
        if (waiting.contains(card)) {
            return;
        }
        waiting.add(card);
        if (waiting.size() > MAX_WAITING) {
            waiting.removeFirst();
        }
    }

    /** Takes only the time the notices could be seen, so one that arrives behind a menu is still read afterwards. */
    void advance(long millis) {
        shown.forEach(entry -> entry.age += millis);
        shown.removeIf(entry -> entry.age >= LIFE_MILLIS);
        while (shown.size() < MAX_VISIBLE && !waiting.isEmpty()) {
            shown.add(new Entry(waiting.removeFirst()));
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
