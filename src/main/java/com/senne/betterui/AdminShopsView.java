package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopArt.Look;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;
import java.util.regex.Pattern;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

/** "Admin shops": a tile for a new shop and a market stall per shop, with a crate on its shelves for every listing. */
final class AdminShopsView implements MenuView {
    static final String TITLE = "Admin shops";

    private static final int NONE = -1;
    private static final int PLACES = 45;
    private static final int PREVIOUS_PAGE = 45;
    private static final int BACK = 49;
    private static final int CREATE = 51;
    private static final int NEXT_PAGE = 53;
    private static final String CREATE_NAME = "Create admin shop";
    private static final String PROCESSING = "Processing...";
    private static final Map<Integer, List<String>> CONTROLS = Map.of(PREVIOUS_PAGE, List.of("Previous page"), BACK, List.of("Back"),
            CREATE, List.of(CREATE_NAME, PROCESSING), NEXT_PAGE, List.of("Next page"));

    private static final int MAX_ROWS = 2;
    private static final int LEAST_ROW = 50;
    private static final int TALLEST_ROW = 130;
    private static final int WIDE_FROM = 500;
    private static final int LARGE_FROM = 320;
    private static final int MEDIUM_FROM = 200;
    private static final int WIDE_COLUMN = 168;
    private static final int COLUMN = 100;
    private static final int MANAGE_FROM = 150;
    private static final int MANAGE_WIDTH = 54;
    private static final int MANAGE_TEXT = 36;

    private static final int GAP = 4;
    private static final int GLYPH = 8;
    private static final int ITEM = 16;
    private static final int STRIPE = 19;
    private static final int FRINGE = 3;
    private static final int POST = 3;
    private static final int BOARD = 8;
    private static final int SEAM = 32;
    private static final int CRATE = 8;
    private static final int CRATE_STEP = 9;
    private static final int CRATES = 15;
    private static final int SHELVES = 3;
    private static final int LEAST_SHELF = 11;
    private static final int SHELF = 17;
    private static final int BACK_WIDTH = 70;
    private static final int SMALL_BACK = 40;
    private static final int PAGE_BUTTON = 62;
    private static final int SMALL_PAGE_BUTTON = 20;
    private static final int PAGER = 90;
    private static final int OVER_ITEM_Z = 200;
    private static final float SMALL = 0.75F;
    private static final float[] STAR_SCALES = {2, 1.5F};
    private static final String ELLIPSIS = "...";

    private static final int CREATE_FILL = 0xFF16303F;
    private static final int CREATE_HOVER = 0xFF1D4055;
    private static final int WALL = 0xFF211912;
    private static final int WALL_LINE = 0xFF17110C;
    private static final int POST_WOOD = 0xFF5A3D25;
    private static final int SHELF_WOOD = 0xFF7A5836;
    private static final int WOOD = 0xFF6B4E2E;
    private static final int WOOD_LIGHT = 0xFF8A6A45;
    private static final int WOOD_DARK = 0xFF3B2A1A;
    private static final int CRATE_WOOD = 0xFF86643B;
    private static final int CRATE_LIGHT = 0xFFA37F4F;
    private static final int CRATE_BAND = 0xFF553C20;
    private static final int WHITE_CLOTH = 0xFFE9ECEC;
    private static final int PURPLE_CLOTH = 0xFF792AAC;
    private static final int CLOTH_LIGHT = 0x3CFFFFFF;
    private static final int CLOTH_SHADE = 0x2D000000;
    private static final int LOCK_WIDTH = 5;
    private static final List<Rect> LOCK = List.of(new Rect(1, 0, 3, 1), new Rect(0, 1, 1, 2), new Rect(4, 1, 1, 2), new Rect(0, 3, 5, 1),
            new Rect(0, 4, 2, 2), new Rect(3, 4, 2, 2), new Rect(0, 6, 5, 1));

    /** One admin shop as the server describes it. */
    record Shop(int slot, String name, long listings) {
        private static final Pattern LISTINGS = Pattern.compile("Listings: (\\d{1,18})");
        private static final String MANAGE = "Click to manage";

        @Nullable
        static Shop of(MenuEntry entry) {
            List<String> lines = entry.lore().lines().map(MenuPainter::clean).filter(line -> !line.isEmpty()).toList();
            if (lines.size() != 2 || !lines.get(1).equals(MANAGE)) {
                return null;
            }
            var count = LISTINGS.matcher(lines.getFirst());
            return count.matches() ? new Shop(entry.slot(), MenuPainter.clean(entry.name()), Long.parseLong(count.group(1))) : null;
        }

        /** The same fact from long to short. */
        List<String> count() {
            return listings == 0 ? List.of("Empty, nothing for sale", "Nothing for sale", "Empty")
                    : List.of(listings == 1 ? "1 listing" : listings + " listings", Long.toString(listings));
        }
    }

    /** The parts of one stall from top to bottom; what is left between the cloth and the counter is the stage. */
    private record Stall(Shop shop, Rect box, int awning, int counter, int text) {
        static Stall of(Shop shop, Rect box) {
            int height = box.height();
            return height >= 115 ? new Stall(shop, box, 14, 8, 46) : height >= 80 ? new Stall(shop, box, 12, 7, MANAGE_TEXT)
                    : height >= 62 ? new Stall(shop, box, 8, 5, 23) : new Stall(shop, box, 6, 4, 20);
        }

        int counterTop() {
            return box.bottom() - text - counter;
        }

        Rect stage() {
            int top = box.y() + awning + FRINGE;
            return new Rect(box.x() + 2 * POST, top, box.width() - 4 * POST, counterTop() - top);
        }

        boolean manages() {
            return text >= MANAGE_TEXT && box.width() >= MANAGE_FROM;
        }
    }

    private final ItemStack star = new ItemStack(Items.NETHER_STAR);
    private final List<Stall> stalls = new ArrayList<>();
    private List<Shop> shops = List.of();
    private List<Cell> cells = List.of();
    private Rect head = new Rect(0, 0, 0, 0);
    private Rect hint = head;
    private boolean wide;
    private boolean large;
    private boolean processing;

    /** Only the menu as every known server sends it; "Economy unavailable" and unknown items keep the ordinary layout. */
    static boolean supports(List<MenuEntry> entries) {
        return has(entries, CREATE) && entries.stream().allMatch(entry -> entry.slot() < PLACES ? Shop.of(entry) != null
                : CONTROLS.getOrDefault(entry.slot(), List.of()).contains(MenuPainter.clean(entry.name())));
    }

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> entries, String query, int page) {
        shops = entries.stream().filter(entry -> entry.slot() < PLACES).map(Shop::of).filter(shop -> shop != null).toList();
        processing = entries.stream().anyMatch(entry -> entry.slot() == CREATE && MenuPainter.clean(entry.name()).equals(PROCESSING));
        wide = area.width() >= WIDE_FROM;
        large = wide && area.height() >= LARGE_FROM;
        boolean medium = area.height() >= MEDIUM_FROM;
        int foot = large ? 28 : medium ? 20 : FlatButton.HEIGHT;
        int free = area.height() - foot - (large ? 10 : medium ? 6 : GAP);
        int heading = large ? 46 : wide && medium ? 30 : 14;
        // The title never costs a row of shops; without its line it stands beside Back.
        if (rows(free - heading) < rows(free) || free - heading < LEAST_ROW) {
            heading = 0;
        }
        head = new Rect(area.x(), area.y(), area.width(), heading);
        Rect body = new Rect(area.x(), area.y() + heading, area.width(), free - heading);

        int first = has(entries, CREATE) ? 1 : 0;
        int columns = Math.max(1, (body.width() + gap()) / ((wide ? WIDE_COLUMN : COLUMN) + gap()));
        int rows = rows(body.height());
        int perPage = rows * columns;
        int pages = Math.max(1, Math.ceilDiv(first + shops.size(), perPage));
        int current = Math.clamp(page, 0, pages - 1);
        int height = Math.min(TALLEST_ROW, (body.height() + gap()) / rows - gap());

        List<Cell> placed = new ArrayList<>();
        stalls.clear();
        for (int i = current * perPage; i < Math.min(first + shops.size(), (current + 1) * perPage); i++) {
            int column = i % columns;
            int left = column * (body.width() + gap()) / columns;
            int right = (column + 1) * (body.width() + gap()) / columns - gap();
            int top = body.y() + i % perPage / columns * (height + gap());
            Rect box = new Rect(body.x() + left, top, right - left, height);
            if (i < first) {
                placed.add(cell(CREATE, box));
            } else {
                Shop shop = shops.get(i - first);
                stalls.add(Stall.of(shop, box));
                placed.add(cell(shop.slot(), box));
            }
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

    // The server ignores every button of this menu until the new shop is there.
    @Override
    public int press(int slot, int button, boolean shift) {
        return shift || processing || cells.stream().noneMatch(cell -> cell.slot() == slot) ? NONE : slot;
    }

    @Override
    public void reset() {
    }

    @Override
    public boolean ownHeading() {
        return true;
    }

    @Override
    public List<String> describe(int id, IntFunction<ItemStack> stacks) {
        if (id == CREATE) {
            return processing ? List.of(PROCESSING) : List.of(CREATE_NAME, "You type a name first");
        }
        return shops.stream().filter(shop -> shop.slot() == id).findFirst()
                .map(shop -> List.of(shop.name(), shop.count().getFirst(), processing ? "Not possible while processing" : "Manage this shop"))
                .orElse(List.of());
    }

    @Override
    public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        new Painter(g, UiFonts.select(font), stacks, processing ? NONE : pointed).draw();
    }

    // On its own every fill is a draw call; this makes it one for the whole part.
    @SuppressWarnings("deprecation")
    private static void together(GuiGraphics g, Runnable fills) {
        g.drawManaged(fills);
    }

    private static boolean has(List<MenuEntry> entries, int slot) {
        return entries.stream().anyMatch(entry -> entry.slot() == slot);
    }

    private static Cell cell(int slot, Rect area) {
        return new Cell(slot, area.x(), area.y(), area.width(), area.height());
    }

    private int gap() {
        return wide ? 7 : GAP;
    }

    private int rows(int height) {
        return Math.clamp((height + gap()) / (LEAST_ROW + gap()), 1, MAX_ROWS);
    }

    // The server turns 45 shops at once, so its buttons wait at the ends of the local pages.
    @Nullable
    private Rect placeFoot(List<Cell> placed, List<MenuEntry> entries, Rect row, int page, int pages) {
        int gap = wide ? 6 : 2;
        int button = wide ? PAGE_BUTTON : SMALL_PAGE_BUTTON;
        int right = row.right();
        // Both keep their place on every server page, so a second click on one never hits the other.
        boolean turns = has(entries, PREVIOUS_PAGE) || has(entries, NEXT_PAGE);
        if (turns) {
            if (has(entries, NEXT_PAGE) && page == pages - 1) {
                placed.add(cell(NEXT_PAGE, new Rect(right - button, row.y(), button, row.height())));
            }
            right -= button + gap;
        }
        Rect pager = null;
        if (turns || pages > 1) {
            pager = pages == 1 ? null : new Rect(right - PAGER, row.y() + (row.height() - FlatButton.HEIGHT) / 2, PAGER, FlatButton.HEIGHT);
            right -= PAGER + gap;
        }
        if (turns) {
            if (has(entries, PREVIOUS_PAGE) && page == 0) {
                placed.add(cell(PREVIOUS_PAGE, new Rect(right - button, row.y(), button, row.height())));
            }
            right -= button + gap;
        }
        int left = row.x();
        if (has(entries, BACK)) {
            int width = wide ? BACK_WIDTH : SMALL_BACK;
            placed.add(cell(BACK, new Rect(left, row.y(), width, row.height())));
            left += width + (wide ? 14 : GAP);
        }
        hint = new Rect(left, row.y(), right - left, row.height());
        return pager;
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
            if (head.height() > 0) {
                heading();
            }
            stalls.forEach(this::stall);
            for (Cell cell : cells) {
                Rect box = new Rect(cell.x(), cell.y(), cell.width(), cell.height());
                boolean hovered = pointed == cell.slot();
                switch (cell.slot()) {
                    case CREATE -> create(box, hovered);
                    case BACK -> button(Icon.BACK, List.of("Back"), box, UiPalette.MUTED, hovered);
                    case PREVIOUS_PAGE -> button(Icon.LEFT, List.of("Previous", "Prev"), box, UiPalette.CYAN, hovered);
                    case NEXT_PAGE -> button(Icon.RIGHT, List.of("Next"), box, UiPalette.CYAN, hovered);
                    default -> {
                    }
                }
            }
            hint();
        }

        private void heading() {
            boolean tall = head.height() >= 30;
            int note = head.right();
            String only = ShopArt.fitting(font, List.of("Admins only"), head.width() / 2 - LOCK_WIDTH - POST);
            if (!only.isEmpty()) {
                note -= font.width(only) + POST + LOCK_WIDTH;
                int x = note;
                int y = head.y() + (large ? 10 : tall ? 4 : 1);
                together(g, () -> LOCK.forEach(run -> g.fill(x + run.x(), y + run.y(), x + run.right(), y + run.bottom(), UiPalette.GOLD)));
                ShopArt.text(g, font, only, x + LOCK_WIDTH + POST, y, 1, UiPalette.GOLD);
            }
            int left = head.x();
            if (tall) {
                float size = large ? 2 : 1.5F;
                ShopArt.item(g, font, star, left + 2, head.y() + 1, size, 0, 0);
                left += large ? 42 : 32;
                String about = ShopArt.fitting(font, List.of("Shops run by the server, not by a player", "Shops run by the server"),
                        head.right() - left);
                ShopArt.text(g, font, about, left, head.y() + (large ? 26 : 17), 1, UiPalette.MUTED);
            }
            float scale = ShopArt.scaleFor(font, TITLE, note - GAP - left, large ? 2.5F : tall ? 1.5F : 1, 1);
            if (scale > 0) {
                ShopArt.text(g, font, TITLE, left, head.y() + (large ? 0 : 1), scale, UiPalette.TEXT);
            }
        }

        private void hint() {
            boolean none = shops.isEmpty();
            List<String> texts = none ? List.of("No admin shops yet", "No shops yet") : List.of("One crate is one listing", "Crate: one listing");
            String text = ShopArt.fitting(font, texts, hint.width() - CRATE - GAP);
            boolean titled = head.height() > 0;
            if (none || !titled) {
                String shown = titled ? text : ShopArt.fitting(font, List.of(TITLE), hint.width());
                ShopArt.text(g, font, shown, hint.x(), middle(hint), 1, titled ? UiPalette.MUTED : UiPalette.TEXT);
            } else if (!text.isEmpty()) {
                together(g, () -> crate(hint.x(), hint.y() + (hint.height() - CRATE) / 2));
                ShopArt.text(g, font, text, hint.x() + CRATE + GAP, middle(hint), 1, UiPalette.MUTED);
            }
        }

        private void create(Rect box, boolean hovered) {
            int fill = processing ? UiPalette.RAISED : hovered ? CREATE_HOVER : CREATE_FILL;
            ShopArt.panel(g, box, fill, processing ? UiPalette.BORDER : UiPalette.CYAN);
            int size = box.height() >= 110 ? 4 : box.height() >= 80 ? 3 : box.height() >= 62 ? 2 : 1;
            int room = box.width() - 2 * GAP;
            String name = ShopArt.fitting(font, processing ? List.of(PROCESSING) : List.of(CREATE_NAME, "Create shop", "Create"), room);
            float scale = size > 2 ? Math.max(1, ShopArt.scaleFor(font, name, room, 1.5F, 1)) : 1;
            String about = ShopArt.fitting(font, processing ? List.of() : List.of("You type a name first", "Name it first"), room);
            int line = Math.round(GLYPH * scale);
            int icon = GLYPH * size;
            int top = box.y() + (box.height() - icon - 6 * size - line - GLYPH) / 2;
            ShopArt.icon(g, processing ? Icon.CLOCK : Icon.PLUS, center(box) - icon / 2, top, size, processing ? UiPalette.MUTED : UiPalette.CYAN);
            int title = top + icon + 4 * size;
            centered(name, box, title, scale, processing ? UiPalette.MUTED : UiPalette.TEXT);
            centered(about, box, title + line + 2 * size, 1, UiPalette.MUTED);
        }

        private void stall(Stall stall) {
            Shop shop = stall.shop();
            Rect box = stall.box();
            boolean hovered = pointed == shop.slot();
            ShopArt.panel(g, box, hovered ? UiPalette.HOVER : UiPalette.RAISED, 0);
            wall(stall);
            stage(stall);
            awning(stall);
            if (stall.manages()) {
                managed(stall, hovered);
            } else {
                int top = box.bottom() - stall.text() + (stall.text() >= MANAGE_TEXT ? 8 : stall.text() > 20 ? 3 : 1);
                int room = box.width() - 2 * GAP;
                float scale = ShopArt.scaleFor(font, shop.name(), room, 1, SMALL);
                float drawn = scale > 0 ? scale : SMALL;
                centered(clipped(shop.name(), room, drawn), box, top + Math.round(GLYPH * (1 - drawn) / 2), drawn, UiPalette.TEXT);
                centered(ShopArt.fitting(font, shop.count(), room), box, top + (stall.text() >= MANAGE_TEXT ? 12 : stall.text() > 20 ? 10 : 9), 1,
                        countColor(shop));
            }
            if (hovered) {
                g.pose().pushPose();
                g.pose().translate(0, 0, OVER_ITEM_Z);
                ShopArt.panel(g, box, 0, UiPalette.CYAN);
                g.pose().popPose();
            }
        }

        private void managed(Stall stall, boolean hovered) {
            Shop shop = stall.shop();
            Rect box = stall.box();
            boolean tall = stall.text() > MANAGE_TEXT;
            int inset = tall ? 10 : 6;
            int height = tall ? 19 : FlatButton.HEIGHT;
            int width = Math.max(MANAGE_WIDTH, font.width("Manage") + 2 * GAP);
            Rect manage = new Rect(box.right() - inset - width, box.bottom() - (tall ? 6 : GAP) - height, width, height);
            ShopArt.button(g, font, manage, null, List.of("Manage"), processing ? Look.OFF : hovered ? Look.PRIMARY : Look.OUTLINED, false);

            int left = box.x() + inset;
            int room = box.width() - 2 * inset;
            float scale = ShopArt.scaleFor(font, shop.name(), room, 1.5F, 1, SMALL);
            float drawn = scale > 0 ? scale : SMALL;
            int top = box.bottom() - stall.text() + (tall ? 7 : 3);
            ShopArt.text(g, font, clipped(shop.name(), room, drawn), left, top + Math.round(GLYPH * (1.5F - drawn) / 2), drawn, UiPalette.TEXT);
            ShopArt.text(g, font, ShopArt.fitting(font, shop.count(), manage.x() - POST - left), left, middle(manage), 1, countColor(shop));
        }

        private static int countColor(Shop shop) {
            return shop.listings() == 0 ? UiPalette.ORANGE : UiPalette.MUTED;
        }

        // The star is the item of the server; the shelves beside it hold a crate for every listing.
        private void stage(Stall stall) {
            Rect stage = stall.stage();
            boolean roomy = stall.manages();
            float scale = 1;
            for (float larger : STAR_SCALES) {
                if (ITEM * larger <= stage.height()) {
                    scale = larger;
                    break;
                }
            }
            int size = Math.round(ITEM * scale);
            int left = stage.x() + (roomy ? 8 : 1);
            int middle = left + size / 2;
            int y = stage.bottom() - (stage.height() - size) / 3 - size / 2;
            int reach = Math.min(Math.min(middle - stall.box().x(), stage.right() - middle), Math.min(y - stage.y(), stage.bottom() - y));
            ShopArt.glow(g, middle, y, Math.max(0, reach), UiPalette.GOLD);
            ShopArt.item(g, font, stacks.apply(stall.shop().slot()), left, y - size / 2, scale, 0, 0);
            int from = left + size + (roomy ? 12 : 5);
            shelves(stall.shop().listings(), new Rect(from, stage.y(), stage.right() - from - 1, stage.height()));
        }

        private void shelves(long listings, Rect room) {
            int across = Math.min(CRATES, (room.width() - 1) / CRATE_STEP);
            if (across <= 0) {
                return;
            }
            int rows = Math.clamp(room.height() / LEAST_SHELF, 1, SHELVES);
            int step = Math.min(SHELF, room.height() / rows);
            int places = rows * across;
            // What finds no place is a number at the end of the last shelf, so the crates never tell a lower count.
            int reserved = listings > places ? Math.ceilDiv(font.width("+" + listings), CRATE_STEP) : 0;
            int shown = (int) Math.min(listings, places - (reserved <= across ? reserved : 0));
            together(g, () -> {
                for (int row = 0; row < rows; row++) {
                    // The lowest row stands on the counter.
                    int floor = room.bottom() - (rows - 1 - row) * step;
                    if (row < rows - 1) {
                        g.fill(room.x(), floor, room.x() + across * CRATE_STEP + 1, floor + 2, SHELF_WOOD);
                    }
                    for (int i = 0; i < Math.min(across, shown - row * across); i++) {
                        crate(room.x() + 1 + i * CRATE_STEP, floor - CRATE);
                    }
                }
            });
            if (reserved > 0 && reserved <= across) {
                int left = room.x() + 1 + (across - reserved) * CRATE_STEP;
                ShopArt.text(g, font, "+" + (listings - shown), left, room.bottom() - GLYPH, 1, UiPalette.TEXT);
            }
        }

        private void crate(int x, int y) {
            g.fill(x, y, x + CRATE, y + CRATE, CRATE_WOOD);
            g.fill(x, y, x + CRATE, y + 1, CRATE_LIGHT);
            g.fill(x, y + 2, x + CRATE, y + 3, CRATE_BAND);
            g.fill(x, y + 6, x + CRATE, y + 7, CRATE_BAND);
        }

        private void wall(Stall stall) {
            Rect box = stall.box();
            int left = box.x() + POST;
            int right = box.right() - POST;
            int top = box.y() + stall.awning();
            int bottom = stall.counterTop();
            together(g, () -> {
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
                g.fill(box.x(), bottom, box.right(), bottom + stall.counter(), WOOD);
                g.fill(box.x(), bottom, box.right(), bottom + 2, WOOD_LIGHT);
                g.fill(box.x(), bottom + stall.counter() - 1, box.right(), bottom + stall.counter(), WOOD_DARK);
            });
        }

        private void awning(Stall stall) {
            Rect r = new Rect(stall.box().x(), stall.box().y(), stall.box().width(), stall.awning());
            // An odd number, so both ends are purple.
            int stripes = Math.max(3, r.width() / STRIPE | 1);
            together(g, () -> {
                for (int i = 0; i < stripes; i++) {
                    int left = r.x() + r.width() * i / stripes;
                    int right = r.x() + r.width() * (i + 1) / stripes;
                    int color = i % 2 == 0 ? PURPLE_CLOTH : WHITE_CLOTH;
                    g.fill(left, r.y(), right, r.bottom(), color);
                    g.fill(left + 1, r.bottom(), right - 1, r.bottom() + FRINGE, color);
                }
                g.fill(r.x(), r.y(), r.right(), r.y() + 2, CLOTH_LIGHT);
                g.fill(r.x(), r.bottom() - FRINGE, r.right(), r.bottom(), CLOTH_SHADE);
            });
        }

        private void button(Icon icon, List<String> labels, Rect box, int color, boolean hovered) {
            ShopArt.panel(g, box, hovered ? UiPalette.HOVER : UiPalette.RAISED, hovered ? UiPalette.CYAN : 0);
            String label = ShopArt.fitting(font, labels, box.width() - 2 * POST - icon.width() - GAP);
            int width = icon.width() + (label.isEmpty() ? 0 : GAP + font.width(label));
            int left = box.x() + (box.width() - width) / 2;
            ShopArt.icon(g, icon, left, box.y() + (box.height() - icon.height()) / 2, 1, processing ? UiPalette.DISABLED : color);
            if (!label.isEmpty()) {
                ShopArt.text(g, font, label, left + icon.width() + GAP, middle(box), 1, processing ? UiPalette.DISABLED : UiPalette.TEXT);
            }
        }

        private static int center(Rect box) {
            return box.x() + box.width() / 2;
        }

        private static int middle(Rect box) {
            return box.y() + (box.height() - GLYPH + 1) / 2;
        }

        private void centered(String value, Rect box, int top, float scale, int color) {
            if (!value.isEmpty()) {
                ShopArt.text(g, font, value, center(box) - Math.round(font.width(value) * scale) / 2, top, scale, color);
            }
        }

        private String clipped(String value, int room, float scale) {
            int space = (int) (room / scale);
            if (font.width(value) <= space) {
                return value;
            }
            int start = space - font.width(ELLIPSIS);
            return start < 0 ? "" : font.plainSubstrByWidth(value, start).stripTrailing() + ELLIPSIS;
        }
    }
}
