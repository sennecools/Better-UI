package com.senne.betterui;

import com.mojang.authlib.GameProfile;
import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopArt.Look;
import com.senne.betterui.Ui.Align;
import com.senne.betterui.Ui.Type;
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
    private static final int ICON = 16;
    private static final int STRIPE = 17;
    private static final int BOARD = 8;
    private static final int SEAM = 32;
    private static final int POST = 3;
    private static final int SIGN = 11;
    private static final int OVER_ITEM_Z = 200;
    private static final float[] HEAD_SCALES = {4.5F, 4, 3, 2.5F, 2, 1.5F, 1};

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

    private record Heading(boolean favorites, int y) {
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
    private List<Integer> controls = List.of();
    private PageFrame frame = PageFrame.of(new Rect(0, 0, 0, 0));
    private Rect body = frame.body();
    private Rect hint = body;
    private boolean titled;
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
        controls = entries.stream().map(MenuEntry::slot).filter(slot -> slot >= PLACES).toList();
        frame = PageFrame.of(area);
        body = frame.body();
        int top = frame.title().height() + frame.size().gap;
        titled = body.height() - top >= ROWS * LEAST_ROW + frame.size().gap;
        if (titled) {
            body = new Rect(body.x(), body.y() + top, body.width(), body.height() - top);
        }

        List<Row> rows = rows();
        int pages = Math.max(1, Math.ceilDiv(rows.size(), ROWS));
        int current = Math.clamp(page, 0, pages - 1);
        placeRows(rows.subList(current * ROWS, Math.min(rows.size(), (current + 1) * ROWS)));

        List<Cell> placed = new ArrayList<>();
        for (Stall stall : stalls) {
            // The heart lies on its stall, and the first cell under the pointer wins.
            placed.add(cell(HEART + stall.shop().slot(), stall.heart()));
            placed.add(cell(stall.shop().slot(), stall.box()));
        }
        Rect pager = pages > 1 || serverPage(false) != NONE || serverPage(true) != NONE ? frame.pager() : null;
        int left = body.x();
        if (controls.contains(BACK)) {
            placed.add(cell(BACK, frame.back()));
            left = frame.back().right() + Ui.WIDE;
        }
        Rect foot = frame.foot();
        hint = new Rect(left, foot.y(), (pager == null ? foot.right() : pager.x() - frame.size().gap) - left, foot.height());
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
        if (!shift && (slot == serverPage(false) || slot == serverPage(true))) {
            return slot;
        }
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
    public int serverPage(boolean next) {
        int slot = next ? NEXT_PAGE : PREVIOUS_PAGE;
        return controls.contains(slot) ? slot : NONE;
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

    private boolean large() {
        return frame.size() == PageFrame.Size.LARGE;
    }

    private int columns(boolean favorites) {
        int columns = Math.clamp((body.width() + frame.size().gap) / ((large() ? WIDE_COLUMN : COLUMN) + frame.size().gap), 1, MAX_COLUMNS);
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

    private void placeRows(List<Row> rows) {
        stalls.clear();
        headings.clear();
        if (rows.isEmpty()) {
            return;
        }
        int gap = frame.size().gap;
        int caption = headingType().height() + Ui.SMALL;
        boolean mixed = rows.size() > 1 && rows.get(0).favorites() != rows.get(1).favorites();
        int captions = !shops.getFirst().favorite() ? 0 : (mixed ? 2 : 1) * caption;
        // Room for two rows, also when the last page has one, so stalls keep their size.
        int free = body.height() - gap - captions;
        // Without favorites the title of the page says it all.
        boolean headed = captions > 0 && low(free, mixed) >= LEAST_ROW;
        if (!headed) {
            free += captions;
        }
        int second = low(free, mixed);
        int y = body.y();
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            if (headed && (i == 0 || mixed)) {
                headings.add(new Heading(row.favorites(), y));
                y += caption;
            }
            int height = Math.min(row.favorites() ? TALL_ROW : LOW_ROW + (mixed ? 0 : 20), i == 0 ? free - second : second);
            int columns = columns(row.favorites());
            for (int column = 0; column < row.shops().size(); column++) {
                int left = column * (body.width() + gap) / columns;
                int right = (column + 1) * (body.width() + gap) / columns - gap;
                stalls.add(Stall.of(row.shops().get(column), new Rect(body.x() + left, y, right - left, height)));
            }
            y += height + gap;
        }
    }

    // The favorites come first, so in a mixed page the second row is the lower one, unless that leaves too little.
    private static int low(int free, boolean mixed) {
        int lower = free * (100 - FAVORITE_SHARE) / 100;
        return mixed && lower >= LEAST_ROW ? lower : free / 2;
    }

    private Type headingType() {
        return large() ? Type.HEADING : Type.BODY;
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
            if (titled) {
                Ui.text(g, font, TITLE, frame.title(), Type.TITLE, Align.LEFT, UiPalette.TEXT);
            }
            headings.forEach(this::heading);
            for (int i = 0; i < stalls.size(); i++) {
                Stall stall = stalls.get(i);
                try (Motion.Scope moving = Motion.card(g, stall.box(), i, pointed == stall.shop().slot())) {
                    stall(stall);
                }
            }
            if (controls.contains(BACK)) {
                Ui.back(g, font, frame.back(), pointed == BACK);
            }
            if (shops.isEmpty()) {
                Ui.text(g, font, NO_SHOPS, body, Type.BODY, Align.CENTER, UiPalette.MUTED);
            } else {
                hint();
            }
        }

        private void heading(Heading heading) {
            Type type = headingType();
            int left = body.x();
            if (heading.favorites()) {
                ShopArt.icon(g, Icon.HEART, left, heading.y() + (type.height() - Icon.HEART.height()) / 2, 1, UiPalette.GOLD);
                left += Icon.HEART.width() + Ui.SMALL;
            }
            Ui.text(g, font, heading.favorites() ? "Your favorites" : "All other shops",
                    new Rect(left, heading.y(), body.right() - left, type.height()), type, Align.LEFT, UiPalette.TEXT);
        }

        private void hint() {
            int start = Icon.HEART_OPEN.width() + Ui.SMALL;
            String text = Ui.fitting(font, List.of("Click a heart to keep a shop on top", "Click a heart to keep it on top",
                    "Heart: keep on top"), hint.width() - start);
            if (!text.isEmpty()) {
                ShopArt.icon(g, Icon.HEART_OPEN, hint.x(), hint.y() + (hint.height() - Icon.HEART_OPEN.height()) / 2, 1, UiPalette.GOLD);
                Ui.text(g, font, text, new Rect(hint.x() + start, hint.y(), hint.width() - start, hint.height()), Type.BODY, Align.LEFT,
                        UiPalette.MUTED);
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
            int inset = stall.text() >= 44 ? Ui.WIDE : Ui.SMALL;
            Rect text = new Rect(box.x() + inset, box.bottom() - stall.text(), box.width() - 2 * inset, stall.text());
            if (stall.visits()) {
                Ui.Button size = stall.text() >= 34 ? Ui.Button.NORMAL : Ui.Button.SMALL;
                int width = size.width(font, null, "Visit");
                Rect visit = new Rect(text.right() - width, text.y() + (text.height() - size.height) / 2, width, size.height);
                Ui.button(g, font, visit, null, List.of("Visit"), Look.QUIET, hovered);
                text = new Rect(text.x(), text.y(), visit.x() - Ui.SMALL - text.x(), text.height());
            }
            label(stall, text, tagged);
            keep(stall);
            if (hovered) {
                over(() -> ShopArt.panel(g, box, 0, UiPalette.CYAN));
            }
        }

        private void label(Stall stall, Rect room, boolean tagged) {
            Shop shop = stall.shop();
            boolean roomy = room.height() >= 34;
            Type type = stall.visits() && roomy ? Type.HEADING : Type.BODY;
            Align align = stall.visits() ? Align.LEFT : Align.CENTER;
            int gap = roomy ? Ui.SMALL : Ui.TIGHT;
            int top = room.y() + (room.height() - type.height() - gap - Type.BODY.height()) / 2;
            Ui.text(g, font, shop.name(), new Rect(room.x(), top, room.width(), type.height()), type, align, nameColor(shop, tagged));
            List<String> count = stall.visits() ? List.of(shop.owner() + ", " + shop.count(), shop.count()) : List.of(shop.count());
            Ui.text(g, font, Ui.fitting(font, count, room.width()), new Rect(room.x(), top + type.height() + gap, room.width(), Type.BODY.height()),
                    Type.BODY, align, UiPalette.MUTED);
        }

        private int nameColor(Shop shop, boolean tagged) {
            return mine(shop) && !tagged ? UiPalette.CYAN : UiPalette.TEXT;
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
            // The corner of a head is empty, so the sign may hang over that part of the picture, a little higher if needed.
            int top = left + width <= middle - size * 3 / 8 ? heart.y() : Math.min(heart.y(), stage.bottom() - size * 3 / 4 - SIGN);
            if (!mine(stall.shop()) || top < stage.y()) {
                return false;
            }
            over(() -> {
                ShopArt.panel(g, new Rect(left, top, width, SIGN), UiPalette.BACKDROP, 0);
                ShopArt.text(g, font, "Yours", left + POST, top + Ui.TIGHT, 1, UiPalette.CYAN);
            });
            return true;
        }

        private void keep(Stall stall) {
            Rect box = stall.heart();
            boolean hovered = pointed == HEART + stall.shop().slot();
            boolean favorite = stall.shop().favorite();
            over(() -> {
                ShopArt.panel(g, box, UiPalette.BACKDROP, hovered ? UiPalette.GOLD : 0);
                Icon icon = favorite ? Icon.HEART : Icon.HEART_OPEN;
                ShopArt.icon(g, icon, box.x() + (box.width() - icon.width()) / 2, box.y() + (box.height() - icon.height() + 1) / 2, 1,
                        favorite || hovered ? UiPalette.GOLD : UiPalette.MUTED);
            });
        }

        @SuppressWarnings("deprecation")
        private void wall(Stall stall) {
            Rect box = stall.box();
            int left = box.x() + POST;
            int right = box.right() - POST;
            int top = box.y() + stall.awning();
            int bottom = stall.shelfTop();
            // On its own every fill is a draw call.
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

        private void over(Runnable drawing) {
            g.pose().pushPose();
            g.pose().translate(0, 0, OVER_ITEM_Z);
            drawing.run();
            g.pose().popPose();
        }
    }
}
