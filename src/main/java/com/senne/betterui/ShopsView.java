package com.senne.betterui;

import com.mojang.authlib.GameProfile;
import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopArt.Look;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** "Shops": a street of market stalls with the head of every owner, the favorites first and larger. */
final class ShopsView implements MenuView {
    static final String TITLE = "Shops";
    /** The heart of a shop has this id plus the slot of the shop. */
    static final int HEART = FIRST_VIRTUAL;
    /** The server sorts the shops again after a favorite, so another one can stand under a double click. */
    static final long SETTLE_MILLIS = 400;

    private static final int NONE = -1;
    private static final int PLACES = 45;
    private static final int EMPTY = 22;
    private static final int PREVIOUS_PAGE = 45;
    private static final int BACK = 49;
    private static final int NEXT_PAGE = 53;
    private static final Map<Integer, String> CONTROLS = Map.of(PREVIOUS_PAGE, "Previous page", BACK, "Back", NEXT_PAGE, "Next page");
    private static final String NO_SHOPS = "No shops yet";

    private static final int ROWS = 2;
    private static final int MAX_COLUMNS = 6;
    private static final int MAX_FAVORITES = 3;
    private static final int WIDE_FROM = 500;
    private static final int LARGE_FROM = 320;
    private static final int MEDIUM_FROM = 200;
    private static final int WIDE_COLUMN = 84;
    private static final int COLUMN = 72;
    private static final int LEAST_ROW = 50;
    private static final int TALL_ROW = 152;
    private static final int LOW_ROW = 116;
    private static final int FAVORITE_SHARE = 57;

    private static final int FULL_STALL = 130;
    private static final int ROOMY_STALL = 100;
    private static final int LOW_STALL = 64;
    private static final int VISIT_FROM = 150;
    private static final int GAP = 4;
    private static final int GLYPH = 8;
    private static final int ICON = 16;
    private static final int STRIPE = 17;
    private static final int BOARD = 8;
    private static final int SEAM = 32;
    private static final int POST = 3;
    private static final int BACK_WIDTH = 70;
    private static final int SMALL_BACK = 40;
    private static final int PAGE_BUTTON = 62;
    private static final int SMALL_PAGE_BUTTON = 20;
    private static final int PAGER = 90;
    private static final int OVER_ITEM_Z = 200;
    private static final float[] HEAD_SCALES = {4.5F, 4, 3, 2.5F, 2, 1.5F, 1};
    private static final float SMALL = 0.75F;
    private static final String ELLIPSIS = "...";

    private static final int WALL = 0xFF211912;
    private static final int WALL_LINE = 0xFF17110C;
    private static final int POST_WOOD = 0xFF5A3D25;
    private static final int WOOD = 0xFF6B4E2E;
    private static final int WOOD_LIGHT = 0xFF8A6A45;
    private static final int WOOD_DARK = 0xFF3B2A1A;
    private static final int WHITE_CLOTH = 0xFFE9ECEC;
    private static final int CLOTH_LIGHT = 0x3CFFFFFF;
    private static final int CLOTH_SHADE = 0x2D000000;
    private static final int SERVER_CLOTH = 0xFF792AAC;
    private static final int[] CLOTHS = {0xFF3AAFD9, 0xFF70B919, 0xFFA12722, 0xFFF07613, 0xFF158991, 0xFFED8DAC, 0xFF546D1B,
            0xFFF8C627, 0xFF35399D, 0xFF724728};
    private static final List<Rect> FULL_HEART = List.of(new Rect(1, 0, 2, 1), new Rect(4, 0, 2, 1), new Rect(0, 1, 7, 3),
            new Rect(1, 4, 5, 1), new Rect(2, 5, 3, 1), new Rect(3, 6, 1, 1));
    private static final List<Rect> OPEN_HEART = List.of(new Rect(1, 0, 2, 1), new Rect(4, 0, 2, 1), new Rect(0, 1, 1, 3),
            new Rect(3, 1, 1, 1), new Rect(6, 1, 1, 3), new Rect(1, 4, 1, 1), new Rect(5, 4, 1, 1), new Rect(2, 5, 1, 1),
            new Rect(4, 5, 1, 1), new Rect(3, 6, 1, 1));
    private static final int HEART_SIZE = 7;

    /** One shop as the server describes it. */
    record Shop(int slot, String name, String owner, long offers, String description, boolean favorite) {
        private static final String OWNER = "Owner: ";
        private static final String LISTINGS = "Listings: ";
        private static final String OPEN = "Left click to open";
        private static final String KEEP = "Right click to favorite";
        private static final String DROP = "Right click to unfavorite";
        private static final String SERVER = "Server";
        private static final Pattern COUNT = Pattern.compile("\\d{1,18}");

        // The text of the shop itself stands between the facts and the gestures, so only the places tell them apart.
        @Nullable
        static Shop of(MenuEntry entry) {
            List<String> lines = entry.lore().lines().map(MenuPainter::clean).filter(line -> !line.isEmpty()).toList();
            int last = lines.size() - 1;
            if (last < 3 || !lines.get(0).startsWith(OWNER) || !lines.get(1).startsWith(LISTINGS) || !lines.get(last - 1).equals(OPEN)
                    || !lines.get(last).equals(KEEP) && !lines.get(last).equals(DROP)) {
                return null;
            }
            String count = lines.get(1).substring(LISTINGS.length());
            return !COUNT.matcher(count).matches() ? null : new Shop(entry.slot(), MenuPainter.clean(entry.name()),
                    lines.get(0).substring(OWNER.length()), Long.parseLong(count), String.join(" ", lines.subList(2, last - 1)),
                    lines.get(last).equals(DROP));
        }

        boolean server() {
            return owner.equals(SERVER);
        }

        String count() {
            return offers == 0 ? "No offers" : offers == 1 ? "1 offer" : offers + " offers";
        }

        /** Always the same for one shop, so players can recognize it. */
        int cloth() {
            return server() ? SERVER_CLOTH : CLOTHS[Math.floorMod((owner + "\n" + name).hashCode(), CLOTHS.length)];
        }
    }

    private record Row(boolean favorites, List<Shop> shops) {
    }

    private record Heading(String text, boolean favorites, int y) {
    }

    /** The parts of one stall from top to bottom; what is left between the cloth and the shelf is for the head. */
    private record Stall(Shop shop, Rect box, int awning, int shelf, int text) {
        static Stall of(Shop shop, Rect box) {
            int height = box.height();
            if (shop.favorite() && height >= FULL_STALL) {
                return new Stall(shop, box, 22, 8, 44);
            }
            return height >= ROOMY_STALL ? new Stall(shop, box, 14, 8, 34)
                    : height >= LOW_STALL ? new Stall(shop, box, 10, 6, 24) : new Stall(shop, box, 6, 4, 21);
        }

        int shelfTop() {
            return box.bottom() - text - shelf;
        }

        Rect stage() {
            int top = box.y() + awning + POST;
            return new Rect(box.x() + 2 * POST, top, box.width() - 4 * POST, shelfTop() - top);
        }

        Rect heart() {
            int size = box.height() >= FULL_STALL ? 19 : box.height() >= ROOMY_STALL ? 17 : 13;
            int inset = box.height() >= ROOMY_STALL ? 7 : 5;
            return new Rect(box.right() - inset - size, box.y() + awning + (box.height() >= ROOMY_STALL ? 6 : POST), size, size);
        }

        boolean visits() {
            return shop.favorite() && box.width() >= VISIT_FROM;
        }
    }

    private final Supplier<String> player;
    private final List<Stall> stalls = new ArrayList<>();
    private final List<Heading> headings = new ArrayList<>();
    private List<Shop> shops = List.of();
    private List<Cell> cells = List.of();
    private Rect body = new Rect(0, 0, 0, 0);
    private Rect hint = body;
    private boolean wide;
    private boolean large;
    private String own = "";
    private boolean settling;
    private long movedAt;

    ShopsView() {
        this(ShopsView::playerName);
    }

    ShopsView(Supplier<String> player) {
        this.player = player;
    }

    private static String playerName() {
        LocalPlayer player = Minecraft.getInstance().player;
        GameProfile profile = player == null ? null : player.getGameProfile();
        return profile == null ? "" : profile.getName();
    }

    /** Only the menu as every known server sends it; "Economy unavailable" and unknown items keep the ordinary layout. */
    static boolean supports(List<MenuEntry> entries) {
        List<MenuEntry> cards = entries.stream().filter(entry -> entry.slot() < PLACES).toList();
        boolean known = entries.stream().filter(entry -> entry.slot() >= PLACES)
                .allMatch(entry -> MenuPainter.clean(entry.name()).equals(CONTROLS.get(entry.slot())));
        return known && !cards.isEmpty() && (none(cards) || cards.stream().allMatch(entry -> Shop.of(entry) != null));
    }

    private static boolean none(List<MenuEntry> cards) {
        return cards.size() == 1 && cards.getFirst().slot() == EMPTY && MenuPainter.clean(cards.getFirst().name()).equals(NO_SHOPS)
                && cards.getFirst().lore().isBlank();
    }

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> entries, String query, int page) {
        shops = entries.stream().filter(entry -> entry.slot() < PLACES).map(Shop::of).filter(shop -> shop != null).toList();
        own = player.get();
        wide = area.width() >= WIDE_FROM;
        large = wide && area.height() >= LARGE_FROM;
        int foot = large ? 26 : area.height() >= MEDIUM_FROM ? 20 : FlatButton.HEIGHT;
        body = new Rect(area.x(), area.y(), area.width(), area.height() - foot - (large ? 10 : area.height() >= MEDIUM_FROM ? 6 : GAP));

        List<Row> rows = rows();
        int pages = Math.max(1, Math.ceilDiv(rows.size(), ROWS));
        int current = Math.clamp(page, 0, pages - 1);
        boolean later = has(entries, PREVIOUS_PAGE);
        placeRows(rows.subList(current * ROWS, Math.min(rows.size(), (current + 1) * ROWS)), later);

        List<Cell> placed = new ArrayList<>();
        for (Stall stall : stalls) {
            // The heart lies on its stall, and the first cell under the pointer wins.
            placed.add(cell(HEART + stall.shop().slot(), stall.heart()));
            placed.add(cell(stall.shop().slot(), stall.box()));
        }
        Rect pager = placeFoot(placed, entries, new Rect(area.x(), area.bottom() - foot, area.width(), foot), current, pages);
        cells = List.copyOf(placed);
        return new MenuLayout(cells, current, pages, pager);
    }

    @Override
    @Nullable
    public Rect searchFrame() {
        return null;
    }

    @Override
    public int press(int slot, int button, boolean shift) {
        if (shift || cells.stream().noneMatch(cell -> cell.slot() == slot)) {
            return NONE;
        }
        Shop shop = shop(slot);
        if (shop == null) {
            return slot;
        }
        long now = Util.getMillis();
        if (settling && now - movedAt < SETTLE_MILLIS) {
            return NONE;
        }
        settling = sentButton(slot, button) == 1;
        movedAt = now;
        return shop.slot();
    }

    /** The server keeps a shop on top after a right click on it, which is what a click on its heart stands for. */
    @Override
    public int sentButton(int id, int button) {
        return heart(id) ? 1 : button;
    }

    @Override
    public void reset() {
    }

    @Override
    public boolean ownHeading() {
        return true;
    }

    // Ctrl and Enter on the stall does the same, so the arrow keys go from shop to shop.
    @Override
    public boolean focusable(int id) {
        return !heart(id);
    }

    @Override
    public List<String> describe(int id, IntFunction<ItemStack> stacks) {
        Shop shop = shop(id);
        if (shop == null) {
            return List.of();
        }
        if (heart(id)) {
            return List.of(shop.favorite() ? "Remove from your favorites" : "Keep this shop on top", shop.name());
        }
        return Stream.of(shop.name(), mine(shop) ? "Your shop" : "Owner: " + shop.owner(), shop.count(), shop.description(),
                shop.favorite() ? "Favorite" : "", "Control and Enter " + (shop.favorite() ? "removes the favorite" : "keeps it on top"))
                .filter(line -> !line.isEmpty()).toList();
    }

    @Override
    public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        new Painter(g, UiFonts.select(font), stacks, pointed).draw();
    }

    private static boolean heart(int id) {
        return id >= HEART && id < HEART + PLACES;
    }

    @Nullable
    private Shop shop(int id) {
        int slot = heart(id) ? id - HEART : id;
        return shops.stream().filter(shop -> shop.slot() == slot).findFirst().orElse(null);
    }

    private boolean mine(Shop shop) {
        return !shop.server() && !own.isEmpty() && shop.owner().equals(own);
    }

    private static boolean has(List<MenuEntry> entries, int slot) {
        return entries.stream().anyMatch(entry -> entry.slot() == slot);
    }

    private int gap() {
        return wide ? 7 : GAP;
    }

    private int columns(boolean favorites) {
        int columns = Math.clamp((body.width() + gap()) / ((wide ? WIDE_COLUMN : COLUMN) + gap()), 1, MAX_COLUMNS);
        return favorites ? Math.clamp(columns - 1, 1, MAX_FAVORITES) : columns;
    }

    private List<Row> rows() {
        List<Row> rows = new ArrayList<>();
        for (boolean favorites : new boolean[]{true, false}) {
            List<Shop> section = shops.stream().filter(shop -> shop.favorite() == favorites).toList();
            int columns = columns(favorites);
            for (int first = 0; first < section.size(); first += columns) {
                rows.add(new Row(favorites, section.subList(first, Math.min(section.size(), first + columns))));
            }
        }
        return rows;
    }

    private void placeRows(List<Row> rows, boolean later) {
        stalls.clear();
        headings.clear();
        if (rows.isEmpty()) {
            return;
        }
        int between = large ? 10 : wide ? 6 : GAP;
        int caption = large ? 18 : wide ? 13 : 11;
        boolean mixed = rows.size() > 1 && rows.get(0).favorites() != rows.get(1).favorites();
        int captions = (mixed ? 2 : 1) * caption;
        // Room for two rows, also when the last page has one, so stalls keep their size.
        int free = body.height() - between - captions;
        boolean headed = low(free, mixed) >= LEAST_ROW;
        if (!headed) {
            free += captions;
        }
        int second = low(free, mixed);
        int y = body.y();
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            if (headed && (i == 0 || mixed)) {
                headings.add(new Heading(heading(row.favorites(), later), row.favorites(), y));
                y += caption;
            }
            int height = Math.min(row.favorites() ? TALL_ROW : LOW_ROW + (mixed ? 0 : 20), i == 0 ? free - second : second);
            int columns = columns(row.favorites());
            for (int column = 0; column < row.shops().size(); column++) {
                int left = column * (body.width() + gap()) / columns;
                int right = (column + 1) * (body.width() + gap()) / columns - gap();
                stalls.add(Stall.of(row.shops().get(column), new Rect(body.x() + left, y, right - left, height)));
            }
            y += height + between;
        }
    }

    // The favorites come first, so in a mixed page the second row is the lower one, unless that leaves too little.
    private static int low(int free, boolean mixed) {
        int lower = free * (100 - FAVORITE_SHARE) / 100;
        return mixed && lower >= LEAST_ROW ? lower : free / 2;
    }

    private String heading(boolean favorites, boolean later) {
        return favorites ? "Your favorites" : shops.getFirst().favorite() ? "All other shops" : later ? "More shops" : "All shops";
    }

    // The server turns 45 shops at once, so its buttons wait at the ends of the local pages. Their room stays free.
    @Nullable
    private Rect placeFoot(List<Cell> placed, List<MenuEntry> entries, Rect row, int page, int pages) {
        int gap = wide ? 6 : 2;
        int button = wide ? PAGE_BUTTON : SMALL_PAGE_BUTTON;
        int right = row.right();
        if (has(entries, NEXT_PAGE) || has(entries, PREVIOUS_PAGE)) {
            if (page == pages - 1 && has(entries, NEXT_PAGE)) {
                placed.add(cell(NEXT_PAGE, new Rect(right - button, row.y(), button, row.height())));
            }
            right -= button + gap;
        }
        Rect pager = null;
        if (pages > 1) {
            pager = new Rect(right - PAGER, row.y() + (row.height() - FlatButton.HEIGHT) / 2, PAGER, FlatButton.HEIGHT);
            right -= PAGER + gap;
        }
        if (has(entries, PREVIOUS_PAGE)) {
            if (page == 0) {
                placed.add(cell(PREVIOUS_PAGE, new Rect(right - button, row.y(), button, row.height())));
            }
            right -= button + gap;
        }
        int left = row.x();
        if (has(entries, BACK)) {
            int width = wide ? BACK_WIDTH : SMALL_BACK;
            placed.add(cell(BACK, new Rect(left, row.y(), width, row.height())));
            left += width + (wide ? 12 : GAP);
        }
        hint = new Rect(left, row.y(), right - left, row.height());
        return pager;
    }

    private static Cell cell(int slot, Rect area) {
        return new Cell(slot, area.x(), area.y(), area.width(), area.height());
    }

    private final class Painter {
        private final GuiGraphics g;
        private final Font font;
        private final IntFunction<ItemStack> stacks;
        private final int pointed;

        Painter(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
            this.g = g;
            this.font = font;
            this.stacks = stacks;
            this.pointed = pointed;
        }

        void draw() {
            headings.forEach(this::heading);
            stalls.forEach(this::stall);
            for (Cell cell : cells) {
                Rect box = new Rect(cell.x(), cell.y(), cell.width(), cell.height());
                switch (cell.slot()) {
                    case BACK -> button(Icon.BACK, List.of("Back"), box, UiPalette.MUTED, pointed == BACK);
                    case PREVIOUS_PAGE -> button(Icon.LEFT, List.of("Previous", "Prev"), box, UiPalette.CYAN, pointed == PREVIOUS_PAGE);
                    case NEXT_PAGE -> button(Icon.RIGHT, List.of("Next"), box, UiPalette.CYAN, pointed == NEXT_PAGE);
                    default -> {
                    }
                }
            }
            if (shops.isEmpty()) {
                centered(NO_SHOPS, body, body.y() + (body.height() - GLYPH) / 2, UiPalette.MUTED);
            } else {
                hint();
            }
        }

        private void heading(Heading heading) {
            float scale = large ? 1.5F : 1;
            int left = body.x();
            if (heading.favorites()) {
                heart(true, left + 1, heading.y() + (int) (GLYPH * scale - HEART_SIZE + 1) / 2, UiPalette.GOLD);
                left += HEART_SIZE + (large ? 7 : GAP);
            }
            ShopArt.text(g, font, heading.text(), left, heading.y(), scale, UiPalette.TEXT);
        }

        private void hint() {
            int start = HEART_SIZE + GAP + 1;
            String text = ShopArt.fitting(font, List.of("Click a heart to keep a shop on top", "Click a heart to keep it on top",
                    "Heart: keep on top"), hint.width() - start);
            if (!text.isEmpty()) {
                heart(false, hint.x(), hint.y() + (hint.height() - HEART_SIZE) / 2, UiPalette.GOLD);
                ShopArt.text(g, font, text, hint.x() + start, middle(hint), 1, UiPalette.MUTED);
            }
        }

        private void stall(Stall stall) {
            Shop shop = stall.shop();
            Rect box = stall.box();
            boolean hovered = pointed == shop.slot();
            ShopArt.panel(g, box, hovered ? UiPalette.HOVER : UiPalette.RAISED, 0);
            wall(stall);
            boolean tagged = head(stall);
            awning(stall);
            if (stall.visits()) {
                favorite(stall, hovered, tagged);
            } else {
                boolean roomy = box.height() >= ROOMY_STALL;
                int top = box.bottom() - stall.text() + (roomy ? 7 : box.height() >= LOW_STALL ? GAP : 2);
                centered(shop.name(), box, top, nameColor(shop, tagged));
                centered(shop.count(), box, top + (roomy ? 13 : box.height() >= LOW_STALL ? 10 : 9), UiPalette.MUTED);
            }
            keep(stall);
            if (hovered) {
                over(() -> ShopArt.panel(g, box, 0, UiPalette.CYAN));
            }
        }

        private int nameColor(Shop shop, boolean tagged) {
            return mine(shop) && !tagged ? UiPalette.CYAN : UiPalette.TEXT;
        }

        private void favorite(Stall stall, boolean hovered, boolean tagged) {
            Shop shop = stall.shop();
            Rect box = stall.box();
            int height = stall.text() >= 44 ? 25 : stall.text() >= 34 ? 20 : FlatButton.HEIGHT;
            int width = stall.text() >= 44 ? 53 : Math.max(40, font.width("Visit") + 2 * GAP + 2);
            int inset = stall.text() >= 44 ? 11 : 6;
            int top = box.bottom() - stall.text();
            Rect visit = new Rect(box.right() - inset - width, top + (stall.text() - height) / 2, width, height);
            ShopArt.button(g, font, visit, null, List.of("Visit"), Look.PRIMARY, hovered);

            int left = box.x() + inset;
            int room = visit.x() - GAP - left;
            float scale = stall.text() < 34 ? 0 : ShopArt.scaleFor(font, shop.name(), room, 1.5F);
            int name = top + (stall.text() >= 44 ? 8 : stall.text() >= 34 ? 5 : 3);
            if (scale > 0) {
                ShopArt.text(g, font, shop.name(), left, name, scale, nameColor(shop, tagged));
            } else {
                line(shop.name(), left, name + (stall.text() >= 34 ? 2 : 0), room, nameColor(shop, tagged));
            }
            String count = ShopArt.fitting(font, List.of(shop.owner() + ", " + shop.count(), shop.count()), room);
            line(count.isEmpty() ? shop.count() : count, left, name + (stall.text() >= 44 ? 18 : stall.text() >= 34 ? 15 : 10), room,
                    UiPalette.MUTED);
        }

        // The picture is the item of the server: the head of the owner, or the star of an admin shop.
        private boolean head(Stall stall) {
            Rect stage = stall.stage();
            float scale = 1;
            for (float larger : HEAD_SCALES) {
                if (ICON * larger <= Math.min(stage.height(), stage.width())) {
                    scale = larger;
                    break;
                }
            }
            int size = Math.round(ICON * scale);
            int middle = stage.x() + stage.width() / 2;
            int y = stage.bottom() - size / 2;
            int reach = Math.min(Math.min(middle - stage.x(), stage.right() - middle), Math.min(y - stage.y(), stage.bottom() - y));
            ShopArt.glow(g, middle, y, Math.max(0, reach), UiPalette.GOLD);
            ShopArt.item(g, font, stacks.apply(stall.shop().slot()), middle - size / 2, stage.bottom() - size, scale, 0, 0);

            Rect heart = stall.heart();
            int width = font.width("Yours") + 6;
            int left = stall.box().right() - heart.right() + stall.box().x();
            // The corner of a head is empty, so the sign may stand over that part of the picture.
            boolean covers = left + width > middle - size * 3 / 8 && heart.y() + 13 > stage.bottom() - size * 3 / 4;
            if (!mine(stall.shop()) || covers) {
                return false;
            }
            over(() -> {
                ShopArt.panel(g, new Rect(left, heart.y(), width, 13), UiPalette.BACKDROP, 0);
                ShopArt.text(g, font, "Yours", left + POST, heart.y() + POST, 1, UiPalette.CYAN);
            });
            return true;
        }

        private void keep(Stall stall) {
            Rect box = stall.heart();
            boolean hovered = pointed == HEART + stall.shop().slot();
            boolean favorite = stall.shop().favorite();
            over(() -> {
                ShopArt.panel(g, box, UiPalette.BACKDROP, hovered ? UiPalette.GOLD : 0);
                heart(favorite, box.x() + (box.width() - HEART_SIZE) / 2, box.y() + (box.height() - HEART_SIZE + 1) / 2,
                        favorite || hovered ? UiPalette.GOLD : UiPalette.MUTED);
            });
        }

        @SuppressWarnings("deprecation")
        private void heart(boolean full, int x, int y, int color) {
            // On its own every fill is a draw call.
            g.drawManaged(() -> (full ? FULL_HEART : OPEN_HEART).forEach(run ->
                    g.fill(x + run.x(), y + run.y(), x + run.right(), y + run.bottom(), color)));
        }

        @SuppressWarnings("deprecation")
        private void wall(Stall stall) {
            Rect box = stall.box();
            int left = box.x() + POST;
            int right = box.right() - POST;
            int top = box.y() + stall.awning();
            int bottom = stall.shelfTop();
            g.drawManaged(() -> {
                g.fill(left, top, right, bottom, WALL);
                for (int row = 0; top + (row + 1) * BOARD <= bottom; row++) {
                    int line = top + (row + 1) * BOARD - 1;
                    g.fill(left, line, right, line + 1, WALL_LINE);
                    for (int x = left + (row * 13 + 5) % SEAM; x < right; x += SEAM) {
                        g.fill(x, line - BOARD + 1, x + 1, line, WALL_LINE);
                    }
                }
                g.fill(left, top, left + POST, bottom, POST_WOOD);
                g.fill(right - POST, top, right, bottom, POST_WOOD);
                g.fill(box.x(), bottom, box.right(), bottom + stall.shelf(), WOOD);
                g.fill(box.x(), bottom, box.right(), bottom + 1, WOOD_LIGHT);
                g.fill(box.x(), bottom + stall.shelf() - 1, box.right(), bottom + stall.shelf(), WOOD_DARK);
            });
        }

        @SuppressWarnings("deprecation")
        private void awning(Stall stall) {
            Rect r = new Rect(stall.box().x(), stall.box().y(), stall.box().width(), stall.awning());
            // An odd number, so both ends have the color of the shop.
            int stripes = Math.max(3, r.width() / STRIPE | 1);
            int cloth = stall.shop().cloth();
            int fringe = stall.awning() >= 10 ? 3 : 2;
            g.drawManaged(() -> {
                for (int i = 0; i < stripes; i++) {
                    int left = r.x() + r.width() * i / stripes;
                    int right = r.x() + r.width() * (i + 1) / stripes;
                    int color = i % 2 == 0 ? cloth : WHITE_CLOTH;
                    g.fill(left, r.y(), right, r.bottom(), color);
                    g.fill(left + 1, r.bottom(), right - 1, r.bottom() + fringe, color);
                }
                g.fill(r.x(), r.y(), r.right(), r.y() + 1, CLOTH_LIGHT);
                g.fill(r.x(), r.bottom() - fringe, r.right(), r.bottom(), CLOTH_SHADE);
            });
        }

        private void button(Icon icon, List<String> labels, Rect box, int color, boolean hovered) {
            ShopArt.panel(g, box, hovered ? UiPalette.HOVER : UiPalette.RAISED, hovered ? UiPalette.CYAN : 0);
            String label = ShopArt.fitting(font, labels, box.width() - 2 * POST - icon.width() - POST);
            int width = icon.width() + (label.isEmpty() ? 0 : POST + font.width(label));
            int left = box.x() + (box.width() - width) / 2;
            ShopArt.icon(g, icon, left, box.y() + (box.height() - icon.height()) / 2, 1, color);
            if (!label.isEmpty()) {
                ShopArt.text(g, font, label, left + icon.width() + POST, middle(box), 1, UiPalette.TEXT);
            }
        }

        private static int middle(Rect box) {
            return box.y() + (box.height() - GLYPH + 1) / 2;
        }

        private void over(Runnable drawing) {
            g.pose().pushPose();
            g.pose().translate(0, 0, OVER_ITEM_Z);
            drawing.run();
            g.pose().popPose();
        }

        private void centered(String value, Rect box, int top, int color) {
            int room = box.width() - 2 * GAP;
            float scale = scale(value, room);
            String shown = fit(value, room, scale);
            int width = Math.round(font.width(shown) * scale);
            text(shown, box.x() + (box.width() - width) / 2, top, scale, color);
        }

        private void line(String value, int left, int top, int room, int color) {
            float scale = scale(value, room);
            text(fit(value, room, scale), left, top, scale, color);
        }

        private void text(String value, int left, int top, float scale, int color) {
            if (!value.isEmpty()) {
                ShopArt.text(g, font, value, left, top + Math.round(GLYPH * (1 - scale) / 2), scale, color);
            }
        }

        private float scale(String value, int room) {
            return font.width(value) <= room ? 1 : SMALL;
        }

        private String fit(String value, int room, float scale) {
            int space = (int) (room / scale);
            if (font.width(value) <= space) {
                return value;
            }
            int start = space - font.width(ELLIPSIS);
            return start < 0 ? "" : font.plainSubstrByWidth(value, start).stripTrailing() + ELLIPSIS;
        }
    }
}
