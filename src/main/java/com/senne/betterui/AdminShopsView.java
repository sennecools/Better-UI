package com.senne.betterui;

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
    private static final int WIDE_COLUMN = 168;
    private static final int COLUMN = 100;
    private static final int MANAGE_FROM = 150;
    private static final int MANAGE_TEXT = 36;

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
    private static final int OVER_ITEM_Z = 200;
    private static final float[] STAR_SCALES = {2, 1.5F};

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
    private List<Integer> controls = List.of();
    private PageFrame frame = PageFrame.of(new Rect(0, 0, 0, 0));
    private boolean titled;
    private boolean paged;
    private boolean processing;

    /** Only the menu as every known server sends it; "Economy unavailable" and unknown items keep the ordinary layout. */
    static boolean supports(List<MenuEntry> entries) {
        return entries.stream().anyMatch(entry -> entry.slot() == CREATE) && entries.stream().allMatch(entry -> entry.slot() < PLACES
                ? Shop.of(entry) != null : CONTROLS.getOrDefault(entry.slot(), List.of()).contains(MenuPainter.clean(entry.name())));
    }

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> entries, String query, int page) {
        shops = entries.stream().filter(entry -> entry.slot() < PLACES).map(Shop::of).filter(shop -> shop != null).toList();
        processing = entries.stream().anyMatch(entry -> entry.slot() == CREATE && MenuPainter.clean(entry.name()).equals(PROCESSING));
        controls = entries.stream().map(MenuEntry::slot).filter(slot -> slot >= PLACES).toList();
        frame = PageFrame.of(area);
        int gap = frame.size().gap;
        Rect body = frame.body();
        int heading = frame.title().height() + gap;
        // The title never costs a row of shops; without its line it stands beside Back.
        titled = rows(body.height() - heading) == rows(body.height()) && body.height() - heading >= LEAST_ROW;
        if (titled) {
            body = new Rect(body.x(), body.y() + heading, body.width(), body.height() - heading);
        }

        int first = controls.contains(CREATE) ? 1 : 0;
        int columns = Math.max(1, (body.width() + gap) / ((frame.size() == PageFrame.Size.LARGE ? WIDE_COLUMN : COLUMN) + gap));
        int rows = rows(body.height());
        int perPage = rows * columns;
        int pages = Math.max(1, Math.ceilDiv(first + shops.size(), perPage));
        int current = Math.clamp(page, 0, pages - 1);
        int height = Math.min(TALLEST_ROW, (body.height() + gap) / rows - gap);

        List<Cell> placed = new ArrayList<>();
        stalls.clear();
        for (int i = current * perPage; i < Math.min(first + shops.size(), (current + 1) * perPage); i++) {
            int column = i % columns;
            int left = column * (body.width() + gap) / columns;
            int right = (column + 1) * (body.width() + gap) / columns - gap;
            int top = body.y() + i % perPage / columns * (height + gap);
            Rect box = new Rect(body.x() + left, top, right - left, height);
            if (i < first) {
                placed.add(cell(CREATE, box));
            } else {
                Shop shop = shops.get(i - first);
                stalls.add(Stall.of(shop, box));
                placed.add(cell(shop.slot(), box));
            }
        }
        if (controls.contains(BACK)) {
            placed.add(cell(BACK, frame.back()));
        }
        paged = pages > 1 || controls.contains(PREVIOUS_PAGE) || controls.contains(NEXT_PAGE);
        cells = List.copyOf(placed);
        return new MenuLayout(cells, current, pages, paged ? frame.pager() : null);
    }

    @Override
    @Nullable
    public Rect searchFrame() {
        return null;
    }

    // The server ignores every button of this menu until the new shop is there.
    @Override
    public int press(int slot, int button, boolean shift) {
        if (!shift && (slot == serverPage(false) || slot == serverPage(true))) {
            return slot;
        }
        return shift || processing || cells.stream().noneMatch(cell -> cell.slot() == slot) ? NONE : slot;
    }

    @Override
    public int serverPage(boolean next) {
        int slot = next ? NEXT_PAGE : PREVIOUS_PAGE;
        return !processing && controls.contains(slot) ? slot : NONE;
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

    private static Cell cell(int slot, Rect area) {
        return new Cell(slot, area.x(), area.y(), area.width(), area.height());
    }

    private int rows(int height) {
        return Math.clamp((height + frame.size().gap) / (LEAST_ROW + frame.size().gap), 1, MAX_ROWS);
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
                heading();
            }
            for (int i = 0; i < stalls.size(); i++) {
                Stall stall = stalls.get(i);
                try (Motion.Scope moving = Motion.card(g, stall.box(), i, pointed == stall.shop().slot())) {
                    stall(stall);
                }
            }
            for (Cell cell : cells) {
                if (cell.slot() == CREATE) {
                    Rect box = new Rect(cell.x(), cell.y(), cell.width(), cell.height());
                    try (Motion.Scope moving = Motion.card(g, box, stalls.size(), !processing && pointed == CREATE)) {
                        create(box, pointed == CREATE);
                    }
                }
            }
            if (controls.contains(BACK)) {
                Ui.button(g, font, frame.back(), Icon.BACK, List.of("Back"), processing ? Look.OFF : Look.QUIET, pointed == BACK);
            }
            hint();
        }

        private void heading() {
            Rect row = frame.title();
            ShopArt.item(g, font, star, row.x(), row.y() + (row.height() - ITEM) / 2, 1, 0, 0);
            int left = row.x() + ITEM + Ui.SMALL;
            String only = Ui.fitting(font, List.of("Admins only"), row.width() / 2 - Icon.LOCK.width() - Ui.SMALL);
            int note = row.right() - font.width(only) - Ui.SMALL - Icon.LOCK.width();
            if (!only.isEmpty()) {
                ShopArt.icon(g, Icon.LOCK, note, row.y() + (row.height() - Icon.LOCK.height()) / 2, 1, UiPalette.GOLD);
                Ui.text(g, font, only, row, Type.BODY, Align.RIGHT, UiPalette.GOLD);
            }
            int right = only.isEmpty() ? row.right() : note - Ui.NORMAL;
            Ui.text(g, font, TITLE, new Rect(left, row.y(), right - left, row.height()), Type.TITLE, Align.LEFT, UiPalette.TEXT);
        }

        private void hint() {
            Rect foot = frame.foot();
            int left = controls.contains(BACK) ? frame.back().right() + Ui.WIDE : foot.x();
            int right = paged ? frame.pager().x() - frame.size().gap : foot.right();
            Rect room = new Rect(left, foot.y(), right - left, foot.height());
            if (!titled) {
                Ui.text(g, font, TITLE, room, Type.BODY, Align.LEFT, UiPalette.TEXT);
                return;
            }
            if (!shops.isEmpty()) {
                room = new Rect(left + CRATE + Ui.SMALL, foot.y(), right - left - CRATE - Ui.SMALL, foot.height());
            }
            String text = Ui.fitting(font, shops.isEmpty() ? List.of("No admin shops yet", "No shops yet")
                    : List.of("One crate is one listing", "Crate: one listing"), room.width());
            if (!shops.isEmpty() && !text.isEmpty()) {
                together(g, () -> crate(left, foot.y() + (foot.height() - CRATE) / 2));
            }
            Ui.text(g, font, text, room, Type.BODY, Align.LEFT, UiPalette.MUTED);
        }

        private void create(Rect box, boolean hovered) {
            if (processing) {
                ShopArt.panel(g, box, UiPalette.RAISED, UiPalette.BORDER);
            } else {
                ShopView.adder(g, box, hovered);
            }
            int size = box.height() >= 110 ? 4 : box.height() >= 80 ? 3 : box.height() >= 62 ? 2 : 1;
            Rect room = new Rect(box.x() + Ui.SMALL, box.y(), box.width() - 2 * Ui.SMALL, box.height());
            Type type = size > 2 ? Type.HEADING : Type.BODY;
            Icon icon = processing ? Icon.CLOCK : Icon.PLUS;
            int top = box.y() + (box.height() - icon.height() * size - 6 * size - type.height() - Type.BODY.height()) / 2;
            ShopArt.icon(g, icon, box.x() + (box.width() - icon.width() * size) / 2, top, size, processing ? UiPalette.MUTED : UiPalette.CYAN);
            int title = top + icon.height() * size + 4 * size;
            String name = Ui.fitting(font, processing ? List.of(PROCESSING) : List.of(CREATE_NAME, "Create shop", "Create"), room.width());
            Ui.text(g, font, name, new Rect(room.x(), title, room.width(), type.height()), type, Align.CENTER,
                    processing ? UiPalette.MUTED : UiPalette.TEXT);
            String about = Ui.fitting(font, processing ? List.of() : List.of("You type a name first", "Name it first"), room.width());
            Ui.text(g, font, about, new Rect(room.x(), title + type.height() + 2 * size, room.width(), Type.BODY.height()), Type.BODY, Align.CENTER,
                    UiPalette.MUTED);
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
                int line = Type.BODY.height();
                int gap = stall.text() >= MANAGE_TEXT ? Ui.SMALL : Ui.TIGHT;
                int top = box.bottom() - stall.text() + (stall.text() - 2 * line - gap) / 2;
                Rect name = new Rect(box.x() + Ui.SMALL, top, box.width() - 2 * Ui.SMALL, line);
                Ui.text(g, font, shop.name(), name, Type.BODY, Align.CENTER, UiPalette.TEXT);
                Ui.text(g, font, Ui.fitting(font, shop.count(), name.width()), new Rect(name.x(), top + line + gap, name.width(), line), Type.BODY,
                        Align.CENTER, countColor(shop));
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
            int inset = tall ? Ui.NORMAL : Ui.SMALL;
            Ui.Button size = tall ? Ui.Button.NORMAL : Ui.Button.SMALL;
            int width = size.width(font, null, "Manage");
            Rect manage = new Rect(box.right() - inset - width, box.bottom() - Ui.SMALL - size.height, width, size.height);
            Ui.button(g, font, manage, null, List.of("Manage"), processing ? Look.OFF : Look.QUIET, hovered);

            int left = box.x() + inset;
            Rect name = new Rect(left, box.bottom() - stall.text() + (tall ? 6 : 3), box.width() - 2 * inset, Type.HEADING.height());
            Ui.text(g, font, shop.name(), name, Type.HEADING, Align.LEFT, UiPalette.TEXT);
            int room = manage.x() - Ui.SMALL - left;
            Ui.text(g, font, Ui.fitting(font, shop.count(), room), new Rect(left, manage.y(), room, manage.height()), Type.BODY,
                    Align.LEFT, countColor(shop));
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
                ShopArt.text(g, font, "+" + (listings - shown), left, room.bottom() - Type.BODY.height(), 1, UiPalette.TEXT);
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
    }
}
