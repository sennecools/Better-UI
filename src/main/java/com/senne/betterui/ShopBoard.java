package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jetbrains.annotations.Nullable;

/** The player's own shop as the server offers it: what every place holds and which buttons work. */
record ShopBoard(String name, long used, long places, List<ShopBoard.Tile> tiles, Set<Integer> actions) {
    static final int PREVIOUS = 45;
    static final int RENAME = 47;
    static final int AS_BUYER = 50;
    static final int INBOX = 51;
    static final int ALL_SHOPS = 52;
    static final int NEXT = 53;

    private static final int PLACES = 36;
    private static final int START = 22;
    private static final int SIGN = 40;
    private static final int SELL = 46;
    private static final int BUY = 48;
    private static final Map<Integer, String> ACTIONS = Map.of(PREVIOUS, "Previous page", RENAME, "Rename shop",
            AS_BUYER, "View as customer", INBOX, "Inbox", ALL_SHOPS, "Marketplace", NEXT, "Next page");
    private static final Pattern USED = Pattern.compile("Slots used: (\\d{1,9})/(\\d{1,9})");
    private static final String PRICE = "Price: ";

    enum Kind {
        LISTING, SELL, FREE, BUY, START, WAIT
    }

    /** One tile. A listing without facts has terms this version cannot read; the price is that of a new place. */
    record Tile(int slot, Kind kind, String name, @Nullable ShopFacts facts, String price) {
    }

    /** Null when the menu shows something else, such as "Economy unavailable" or a shop that is called "My shop". */
    @Nullable
    static ShopBoard of(List<MenuEntry> entries) {
        Map<Integer, MenuEntry> slots = new HashMap<>();
        entries.forEach(entry -> slots.put(entry.slot(), entry));
        Set<Integer> actions = ACTIONS.keySet().stream().filter(slot -> named(slots.get(slot), ACTIONS.get(slot)))
                .collect(Collectors.toUnmodifiableSet());
        MenuEntry sign = slots.get(SIGN);
        if (sign == null) {
            MenuEntry start = slots.get(START);
            Kind kind = named(start, "Open your shop") ? Kind.START : named(start, "Processing...") ? Kind.WAIT : null;
            return kind == null ? null : new ShopBoard("My shop", 0, 0, List.of(tile(start, kind)), actions);
        }
        Matcher used = lines(sign).stream().map(USED::matcher).filter(Matcher::matches).findFirst().orElse(null);
        return used == null ? null : new ShopBoard(MenuPainter.clean(sign.name()), Long.parseLong(used.group(1)),
                Long.parseLong(used.group(2)), tiles(slots), actions);
    }

    boolean started() {
        return tiles.stream().noneMatch(tile -> tile.kind() == Kind.START || tile.kind() == Kind.WAIT);
    }

    long free() {
        return Math.max(0, places - used);
    }

    boolean offers(int slot) {
        return actions.contains(slot) || tiles.stream().anyMatch(tile -> tile.slot() == slot && tile.kind() != Kind.WAIT);
    }

    private static List<Tile> tiles(Map<Integer, MenuEntry> slots) {
        List<Tile> listings = new ArrayList<>();
        List<Tile> free = new ArrayList<>();
        slots.values().stream().filter(entry -> entry.slot() < PLACES).sorted(Comparator.comparingInt(MenuEntry::slot)).forEach(entry -> {
            boolean empty = named(entry, "Empty slot") && lines(entry).equals(List.of("Click to sell an item"));
            (empty ? free : listings).add(tile(entry, empty ? Kind.FREE : Kind.LISTING));
        });
        List<Tile> tiles = new ArrayList<>(listings);
        if (named(slots.get(SELL), "Sell an item")) {
            // Another server page can hold the free places, so the tile does not depend on one.
            tiles.add(tile(slots.get(SELL), Kind.SELL));
            tiles.addAll(free.subList(Math.min(1, free.size()), free.size()));
        } else {
            tiles.addAll(free);
        }
        if (named(slots.get(BUY), "Buy an extra slot")) {
            tiles.add(tile(slots.get(BUY), Kind.BUY));
        }
        return List.copyOf(tiles);
    }

    private static Tile tile(MenuEntry entry, Kind kind) {
        String price = kind != Kind.BUY ? "" : lines(entry).stream().filter(line -> line.startsWith(PRICE)).findFirst()
                .map(line -> line.substring(PRICE.length())).orElse("");
        return new Tile(entry.slot(), kind, MenuPainter.clean(entry.name()), kind == Kind.LISTING ? ShopFacts.of(entry) : null, price);
    }

    private static boolean named(@Nullable MenuEntry entry, String name) {
        return entry != null && MenuPainter.clean(entry.name()).equals(name);
    }

    private static List<String> lines(MenuEntry entry) {
        return entry.lore().lines().map(MenuPainter::clean).filter(line -> !line.isEmpty()).toList();
    }

    /** Equal tiles, page by page. Full ones have the picture above the text, compact ones beside it. */
    record Grid(Rect room, int gap, int columns, int rows, int height, boolean full) {
        static final int MIN_FULL_WIDTH = 118;
        static final int MIN_FULL_HEIGHT = 112;
        static final int MIN_WIDTH = 96;
        static final int MIN_HEIGHT = 56;
        private static final int MAX_FULL_HEIGHT = 140;
        private static final int MAX_HEIGHT = 96;
        private static final int WIDE_FROM = 600;
        private static final int WIDE_GAP = 7;
        private static final int GAP = 4;
        private static final int TIGHT_GAP = 2;
        // Width to height of a compact tile with a square picture and three short lines.
        private static final double SHAPE = 1.8;

        static Grid of(Rect room, int count) {
            int tiles = Math.max(1, count);
            int gap = room.width() >= WIDE_FROM ? WIDE_GAP : room.height() >= 2 * MIN_HEIGHT + GAP ? GAP : TIGHT_GAP;
            int columns = fitting(room.width(), MIN_FULL_WIDTH, gap);
            if (columns > 0 && columns * fitting(room.height(), MIN_FULL_HEIGHT, gap) >= tiles) {
                int rows = Math.ceilDiv(tiles, columns);
                return new Grid(room, gap, columns, rows, Math.min(MAX_FULL_HEIGHT, share(room.height(), rows, gap)), true);
            }
            int most = Math.max(1, fitting(room.width(), MIN_WIDTH, gap));
            int rows = Math.max(1, fitting(room.height(), MIN_HEIGHT, gap));
            Grid best = compact(room, gap, most, rows);
            for (int fewer = most; fewer > 0 && fewer * rows >= tiles; fewer--) {
                Grid grid = compact(room, gap, fewer, Math.ceilDiv(tiles, fewer));
                if (fewer == most || grid.distance() < best.distance()) {
                    best = grid;
                }
            }
            return best;
        }

        int perPage() {
            return columns * rows;
        }

        Rect tile(int index) {
            int column = index % columns;
            int left = column * (room.width() + gap) / columns;
            int right = (column + 1) * (room.width() + gap) / columns - gap;
            return new Rect(room.x() + left, room.y() + index / columns * (height + gap), right - left, height);
        }

        private static Grid compact(Rect room, int gap, int columns, int rows) {
            return new Grid(room, gap, columns, rows, Math.min(MAX_HEIGHT, share(room.height(), rows, gap)), false);
        }

        private double distance() {
            return Math.abs((double) share(room.width(), columns, gap) / height - SHAPE);
        }

        private static int fitting(int space, int size, int gap) {
            return (space + gap) / (size + gap);
        }

        private static int share(int space, int count, int gap) {
            return Math.max(1, (space + gap) / count - gap);
        }
    }
}
