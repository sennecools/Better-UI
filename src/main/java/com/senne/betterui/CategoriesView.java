package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopArt.Look;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import org.jetbrains.annotations.Nullable;

/** The categories as things on shelves. The marketplace and the listing forms open the same menu, so no text says which one asked. */
final class CategoriesView implements MenuView {
    static final String TITLE = "Categories";

    private static final int NONE = -1;
    private static final int ALL = 0;
    private static final int FIRST = 1;
    private static final int BACK = 22;
    private static final int SHELF_PLACES = 5;
    private static final int MOST = 2 * SHELF_PLACES;
    private static final String ALL_NAME = "All categories";
    private static final String BACK_NAME = "Back";
    private static final List<String> HEADING = List.of("Choose a category", "Categories");
    private static final List<String> MARKET = List.of("Market: every item", "Market: all");
    private static final List<String> LISTING = List.of("Listing: stays the same", "Listing: no change");

    private static final int GAP = 4;
    private static final int GLYPH = 8;
    private static final int LINE = 10;
    private static final int SPRITE = 16;
    private static final int BOARD = 20;
    private static final int CARD_TEXT = 2 * GLYPH + 2 * LINE + 3 * GAP;
    private static final int PLANK_LINES = 8;
    private static final int GRID_COLUMNS = 4;
    private static final int GRID_GAP = 2;
    private static final float[] LARGE = {2, 1.5F, 1};
    private static final float[] SMALL = {1, 0.75F, 0.5F};
    private static final float[] ICONS = {2, 1.5F, 1};
    private static final String ELLIPSIS = "...";

    private static final int ALL_FILL = 0xFF16303F;
    private static final int ALL_HOVER = 0xFF1D4055;
    private static final int WALL = 0xFF1A1512;
    private static final int WALL_LINE = 0xFF120E0C;
    private static final int POST = 0xFF3B2A1C;
    private static final int PLANK = 0xFF6B4A2B;
    private static final int PLANK_LIGHT = 0xFF8A6540;
    private static final int PLANK_DARK = 0xFF35240F;

    /** One thing in a picture: its middle and its foot from the middle of the floor, in the measures of the sketch. */
    private record Thing(ItemStack stack, int x, int foot, int size) {
        static Thing of(Item item, int x, int foot, int size) {
            return new Thing(new ItemStack(item), x, foot, size);
        }
    }

    /** Things from back to front, around their own middle. */
    private record Scene(List<Thing> things, float middle) {
        private static final float WIDTH = 84;
        private static final float HEIGHT = 72;

        static Scene of(Thing... things) {
            List<Thing> all = List.of(things);
            float left = (float) all.stream().mapToDouble(thing -> thing.x() - thing.size() / 2.0).min().orElse(0);
            float right = (float) all.stream().mapToDouble(thing -> thing.x() + thing.size() / 2.0).max().orElse(0);
            return new Scene(all, (left + right) / 2);
        }
    }

    /** Made on the first drawing and then kept, because making stacks for every frame is a waste. */
    private static final class Scenes {
        private static final Map<String, Scene> OF_CATEGORY = Map.of(
                "Building", Scene.of(Thing.of(Items.STONE_BRICKS, -1, -27, 34), Thing.of(Items.BRICKS, -20, 0, 34),
                        Thing.of(Items.OAK_PLANKS, 18, 0, 34)),
                "Nature", Scene.of(Thing.of(Items.OAK_SAPLING, 0, -37, 34), Thing.of(Items.GRASS_BLOCK, 0, 0, 46), Thing.of(Items.POPPY, 33, 0, 24)),
                "Redstone", Scene.of(Thing.of(Items.REDSTONE, 22, -31, 26), Thing.of(Items.REDSTONE_LAMP, -17, 0, 40),
                        Thing.of(Items.PISTON, 22, 0, 32)),
                "Tools", Scene.of(Thing.of(Items.FISHING_ROD, 22, -10, 40), Thing.of(Items.IRON_PICKAXE, -9, 0, 58),
                        Thing.of(Items.COMPASS, 28, 0, 26)),
                "Combat", Scene.of(Thing.of(Items.IRON_CHESTPLATE, 20, 0, 42), Thing.of(Items.IRON_SWORD, -13, 0, 58)),
                "Food", Scene.of(Thing.of(Items.GOLDEN_APPLE, 23, 0, 34), Thing.of(Items.BREAD, -13, 0, 50),
                        Thing.of(Items.COOKED_BEEF, 12, -34, 32)),
                "Brewing", Scene.of(Thing.of(Items.BREWING_STAND, 0, -3, 54),
                        new Thing(PotionContents.createItemStack(Items.POTION, Potions.HEALING), -29, 0, 30),
                        new Thing(PotionContents.createItemStack(Items.POTION, Potions.SWIFTNESS), 29, 0, 30)),
                "Enchanting", Scene.of(Thing.of(Items.ENCHANTED_BOOK, -8, 0, 56), Thing.of(Items.EXPERIENCE_BOTTLE, 27, 0, 32)),
                "Ingredients", Scene.of(Thing.of(Items.DIAMOND, 0, -25, 38), Thing.of(Items.IRON_INGOT, -18, 0, 40),
                        Thing.of(Items.GOLD_INGOT, 20, 0, 36)),
                "Misc", Scene.of(Thing.of(Items.PAINTING, -14, -8, 48), Thing.of(Items.MUSIC_DISC_CAT, 24, 0, 36)));
        private static final List<Thing> BEHIND_BARREL = List.of(Thing.of(Items.DIAMOND_PICKAXE, -24, -88, 56), Thing.of(Items.ELYTRA, 24, -94, 48),
                Thing.of(Items.BREAD, -36, -72, 38), Thing.of(Items.ENCHANTED_BOOK, 34, -72, 40), Thing.of(Items.DIAMOND, 4, -112, 38));
        private static final Thing BARREL = Thing.of(Items.BARREL, 0, 0, 100);
        private static final float BARREL_WIDTH = 112;
        private static final float BARREL_HEIGHT = 152;
        private static final float MOST_BARREL = 1.1F;
        // The barrel is a deep block: only this far apart do the things stay behind it.
        private static final int BARREL_Z = 30;
        private static final int BEHIND_Z = -50;
    }

    /** One choice as the server named it. */
    private record Choice(int slot, String name) {
    }

    private List<Choice> choices = List.of();
    private List<Cell> cells = List.of();
    private List<Rect> shelves = List.of();
    private Rect title = new Rect(0, 0, 0, 0);
    private boolean wide;

    /** Whether this is the menu with "All categories" first, one to ten categories right behind it and a way back. */
    static boolean supports(List<MenuEntry> entries) {
        return !choices(entries).isEmpty();
    }

    // Every other item would be left out of the picture, so then the ordinary layout shows the menu.
    private static List<Choice> choices(List<MenuEntry> entries) {
        List<Choice> found = new ArrayList<>();
        boolean back = false;
        for (MenuEntry entry : entries) {
            String name = MenuPainter.clean(entry.name());
            if (entry.slot() == BACK) {
                back = name.equals(BACK_NAME);
            } else if (entry.slot() != found.size() || name.isEmpty() || entry.slot() == ALL && !name.equals(ALL_NAME)) {
                return List.of();
            } else {
                found.add(new Choice(entry.slot(), name));
            }
        }
        return back && found.size() > FIRST && found.size() <= FIRST + MOST ? List.copyOf(found) : List.of();
    }

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> entries, String query, int page) {
        choices = choices(entries);
        shelves = List.of();
        if (choices.isEmpty()) {
            cells = List.of();
            return new MenuLayout(cells, 0, 1, null);
        }
        wide = area.width() >= 480 && area.height() >= 200;
        boolean large = wide && area.height() >= 300;
        int gap = large ? 10 : wide ? 6 : GAP;
        int back = large ? 26 : wide ? 22 : FlatButton.HEIGHT;
        title = new Rect(area.x(), area.y(), area.width(), wide ? 2 * GLYPH : GLYPH);
        Rect foot = new Rect(area.x(), area.bottom() - back, Math.min(area.width(), 70), back);
        Rect body = new Rect(area.x(), title.bottom() + gap, area.width(), foot.y() - 2 * gap - title.bottom());
        List<Cell> placed = new ArrayList<>();
        if (wide) {
            shelve(placed, body);
        } else {
            grid(placed, body);
        }
        placed.add(cell(BACK, foot));
        cells = List.copyOf(placed);
        return new MenuLayout(cells, 0, 1, null);
    }

    private void shelve(List<Cell> placed, Rect body) {
        Rect card = new Rect(body.x(), body.y(), body.width() * 146 / 647, body.height());
        placed.add(cell(ALL, card));
        int left = card.right() + 8;
        int width = body.right() - left;
        int rows = (choices.size() - FIRST + SHELF_PLACES - 1) / SHELF_PLACES;
        int between = body.height() >= 250 ? 8 : 6;
        List<Rect> boards = new ArrayList<>();
        for (int row = 0; row < rows; row++) {
            int top = body.y() + row * (body.height() + between) / rows;
            int bottom = body.y() + (row + 1) * (body.height() + between) / rows - between;
            boards.add(new Rect(left, top, width, bottom - top));
        }
        shelves = List.copyOf(boards);
        for (Choice choice : choices.subList(FIRST, choices.size())) {
            int index = choice.slot() - FIRST;
            Rect shelf = shelves.get(index / SHELF_PLACES);
            int from = shelf.x() + index % SHELF_PLACES * width / SHELF_PLACES;
            int to = shelf.x() + (index % SHELF_PLACES + 1) * width / SHELF_PLACES;
            placed.add(cell(choice.slot(), new Rect(from, shelf.y(), to - from, shelf.height())));
        }
    }

    private void grid(List<Cell> placed, Rect body) {
        int rows = (choices.size() + GRID_COLUMNS - 1) / GRID_COLUMNS;
        for (Choice choice : choices) {
            int column = choice.slot() % GRID_COLUMNS;
            int row = choice.slot() / GRID_COLUMNS;
            int left = body.x() + column * (body.width() + GRID_GAP) / GRID_COLUMNS;
            int right = body.x() + (column + 1) * (body.width() + GRID_GAP) / GRID_COLUMNS - GRID_GAP;
            int top = body.y() + row * (body.height() + GRID_GAP) / rows;
            int bottom = body.y() + (row + 1) * (body.height() + GRID_GAP) / rows - GRID_GAP;
            placed.add(cell(choice.slot(), new Rect(left, top, right - left, bottom - top)));
        }
    }

    private static Cell cell(int slot, Rect box) {
        return new Cell(slot, box.x(), box.y(), box.width(), box.height());
    }

    @Override
    @Nullable
    public Rect searchFrame() {
        return null;
    }

    @Override
    public boolean ownHeading() {
        return true;
    }

    @Override
    public int press(int slot, int button, boolean shift) {
        return !shift && cells.stream().anyMatch(cell -> cell.slot() == slot) ? slot : NONE;
    }

    @Override
    public void reset() {
    }

    // A listing form keeps its old category after this choice, which its name does not tell.
    @Override
    public List<String> describe(int id, IntFunction<ItemStack> stacks) {
        return id != ALL || choices.isEmpty() ? List.of()
                : List.of(ALL_NAME, "In the marketplace this shows every item", "In a listing the category stays the same");
    }

    @Override
    public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        if (!choices.isEmpty()) {
            new Painter(g, UiFonts.select(font), stacks, pointed).draw();
        }
    }

    // On its own every fill is a draw call; this makes it one for the whole part.
    @SuppressWarnings("deprecation")
    private static void together(GuiGraphics g, Runnable fills) {
        g.drawManaged(fills);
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
            heading();
            shelves.forEach(this::shelf);
            for (Cell cell : cells) {
                Rect box = new Rect(cell.x(), cell.y(), cell.width(), cell.height());
                boolean hovered = cell.slot() == pointed;
                if (cell.slot() == BACK) {
                    ShopArt.button(g, font, box, Icon.BACK, List.of(BACK_NAME), Look.QUIET, hovered);
                } else if (!wide) {
                    tile(choices.get(cell.slot()), box, hovered);
                } else if (cell.slot() == ALL) {
                    everything(box, hovered);
                } else {
                    place(choices.get(cell.slot()), box, hovered);
                }
            }
        }

        private void heading() {
            for (String text : HEADING) {
                float scale = ShopArt.scaleFor(font, text, title.width(), wide ? LARGE : SMALL);
                if (scale > 0) {
                    ShopArt.text(g, font, text, title.x(), title.y(), scale, UiPalette.TEXT);
                    return;
                }
            }
        }

        private void shelf(Rect box) {
            int floor = box.bottom() - BOARD;
            together(g, () -> {
                g.fill(box.x(), box.y(), box.right(), floor, WALL);
                for (int y = box.y() + PLANK_LINES; y < floor; y += PLANK_LINES) {
                    g.fill(box.x(), y, box.right(), y + 1, WALL_LINE);
                }
                g.fill(box.x(), floor, box.right(), box.bottom(), PLANK);
                g.fill(box.x(), floor, box.right(), floor + 2, PLANK_LIGHT);
                g.fill(box.x(), box.bottom() - 2, box.right(), box.bottom(), PLANK_DARK);
                for (int i = 1; i < SHELF_PLACES; i++) {
                    int x = box.x() + i * box.width() / SHELF_PLACES;
                    g.fill(x - 1, box.y(), x + 1, floor, POST);
                }
            });
        }

        private void place(Choice choice, Rect box, boolean hovered) {
            Rect wall = new Rect(box.x() + 1, box.y() + 1, box.width() - 2, box.height() - BOARD - 1);
            glow(wall, hovered ? UiPalette.CYAN : UiPalette.GOLD);
            Scene scene = Scenes.OF_CATEGORY.get(choice.name());
            if (scene == null) {
                float scale = Math.min(3, whole(Math.min(wall.width(), wall.height()) / (float) SPRITE));
                int size = Math.round(SPRITE * scale);
                ShopArt.item(g, font, stacks.apply(choice.slot()), center(wall) - size / 2, wall.bottom() - size, scale, 0, 0);
            } else {
                float scale = Math.min(wall.width() / Scene.WIDTH, wall.height() / Scene.HEIGHT);
                List<Thing> things = scene.things();
                for (int i = 0; i < things.size(); i++) {
                    // Blocks have depth: without a step towards the viewer they would cut through each other.
                    thing(things.get(i), wall, wall.bottom(), scene.middle(), scale, Math.round((i - (things.size() - 1) / 2F) * 30 * scale));
                }
            }
            Rect label = new Rect(box.x() + 5, box.bottom() - BOARD + 2, box.width() - 10, BOARD - 4);
            ShopArt.panel(g, label, hovered ? UiPalette.HOVER : UiPalette.BACKDROP, hovered ? UiPalette.CYAN : 0);
            name(choice.name(), label, label.y() + (label.height() - GLYPH) / 2, hovered ? UiPalette.CYAN : UiPalette.TEXT);
        }

        private void everything(Rect box, boolean hovered) {
            ShopArt.panel(g, box, hovered ? ALL_HOVER : ALL_FILL, UiPalette.CYAN);
            Rect picture = new Rect(box.x() + GAP, box.y() + GAP, box.width() - 2 * GAP, box.height() - CARD_TEXT - 2 * GAP);
            glow(picture, UiPalette.CYAN);
            float scale = Math.min(Scenes.MOST_BARREL, Math.min(picture.width() / Scenes.BARREL_WIDTH, picture.height() / Scenes.BARREL_HEIGHT));
            int floor = picture.bottom() - Math.round((picture.height() - Scenes.BARREL_HEIGHT * scale) / 2);
            Scenes.BEHIND_BARREL.forEach(thing -> thing(thing, picture, floor, 0, scale, Scenes.BEHIND_Z));
            thing(Scenes.BARREL, picture, floor, 0, scale, Scenes.BARREL_Z);

            int room = box.width() - 2 * GAP;
            int y = box.bottom() - CARD_TEXT;
            float size = ShopArt.scaleFor(font, ALL_NAME, room, LARGE);
            centered(ALL_NAME, center(box), y, size > 0 ? size : 0.75F, UiPalette.TEXT);
            y += 2 * GLYPH + GAP;
            centered(ShopArt.fitting(font, MARKET, room), center(box), y, 1, UiPalette.MUTED);
            centered(ShopArt.fitting(font, LISTING, room), center(box), y + LINE, 1, UiPalette.MUTED);
        }

        private void tile(Choice choice, Rect box, boolean hovered) {
            boolean all = choice.slot() == ALL;
            ShopArt.panel(g, box, all ? hovered ? ALL_HOVER : ALL_FILL : hovered ? UiPalette.HOVER : UiPalette.RAISED,
                    all || hovered ? UiPalette.CYAN : 0);
            int text = box.bottom() - GLYPH - 2;
            int height = text - box.y() - 3;
            for (float scale : ICONS) {
                int size = Math.round(SPRITE * scale);
                if (size <= height && size <= box.width()) {
                    ShopArt.item(g, font, stacks.apply(choice.slot()), center(box) - size / 2, box.y() + 2 + (height - size) / 2, scale, 0, 0);
                    break;
                }
            }
            if (text >= box.y()) {
                boolean fits = !all || font.width(ALL_NAME) <= box.width() - 2 * GAP;
                name(fits ? choice.name() : "All", box, text, all || hovered ? UiPalette.CYAN : UiPalette.TEXT);
            }
        }

        private void thing(Thing thing, Rect room, int floor, float middle, float scale, int z) {
            float shown = whole(thing.size() * scale / SPRITE);
            int size = Math.round(SPRITE * shown);
            if (size <= 0) {
                return;
            }
            int left = Math.round(center(room) + (thing.x() - middle) * scale - size / 2F);
            int top = Math.round(floor + thing.foot() * scale) - size;
            g.pose().pushPose();
            g.pose().translate(0, 0, z);
            ShopArt.item(g, font, thing.stack(), Math.max(room.x(), Math.min(left, room.right() - size)), Math.max(room.y(), top), shown, 0, 0);
            g.pose().popPose();
        }

        private void glow(Rect room, int color) {
            int radius = Math.min(room.width(), room.height()) / 2;
            if (radius > 0) {
                ShopArt.glow(g, center(room), room.y() + room.height() / 2, radius, color);
            }
        }

        private void name(String value, Rect box, int y, int color) {
            int room = box.width() - 2;
            float scale = ShopArt.scaleFor(font, value, room, SMALL);
            String text = scale > 0 ? value : clipped(value, room);
            float drawn = scale > 0 ? scale : 1;
            centered(text, center(box), y + Math.round(GLYPH * (1 - drawn) / 2), drawn, color);
        }

        private String clipped(String value, int room) {
            int head = room - font.width(ELLIPSIS);
            return head < 0 ? "" : font.plainSubstrByWidth(value, head).stripTrailing() + ELLIPSIS;
        }

        private void centered(String value, int x, int y, float scale, int color) {
            if (!value.isEmpty()) {
                ShopArt.text(g, font, value, x - Math.round(font.width(value) * scale) / 2, y, scale, color);
            }
        }

        // Half steps keep the pixels of an item even; only a very small one needs less.
        private static float whole(float scale) {
            return scale < 1 ? scale : (int) (scale * 2) / 2F;
        }

        private static int center(Rect box) {
            return box.x() + box.width() / 2;
        }
    }
}
