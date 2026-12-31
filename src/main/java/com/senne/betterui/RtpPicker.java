package com.senne.betterui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuPainter.Details;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopArt.Look;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.FoliageColor;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;

/** The biomes or structures of Random Teleport: a page of at most twelve pictures beside a large preview of the chosen one. */
final class RtpPicker {
    private static final int LIST_SLOTS = 45;
    private static final int BACK = 45;
    private static final int SEARCH = 46;
    private static final int PREVIOUS = 48;
    private static final int PAGE = 49;
    private static final int NEXT = 50;
    private static final int MOD = 52;

    private static final int LEFT_SHARE = 400;
    private static final int SHARE_SUM = 650;
    private static final int TALL = 300;
    private static final int ROOMY = 200;
    private static final int NOTE_FROM = 150;

    private static final int GLYPH = 8;
    private static final int ICON = 16;
    private static final int FIND_WIDTH = 18;
    private static final int MOD_WIDTH = 150;
    private static final int MOST_COLUMNS = 4;
    private static final int LEAST_CARD_WIDTH = 62;
    private static final int CARD_HEIGHT = 54;
    private static final int LOW_CARD_HEIGHT = 38;
    private static final int LARGE_CARD = 80;
    private static final int TWO_LINES_FROM = 52;
    private static final int NAME_HEIGHT = 2 * Ui.LINE - 2;
    private static final int STACKED_BELOW = 160;
    private static final int LEAST_SCENE = 16;
    private static final int BLOCK = 16;
    private static final int LEAST_FLOOR = 3;
    private static final int LOW_FLOOR_SHARE = 8;
    private static final int LARGE_FLOOR_FROM = 120;
    private static final int BACKDROP_ROWS = 4;
    private static final int BACKDROP_SIDE = 40;
    private static final int LONGEST_TRUNK = 3;
    private static final int WALL_SHADE = 140;

    private static final float[] CARD_SCALES = {2.5F, 2, 1.5F, 1};
    private static final float[] PREVIEW_SCALES = {5, 4, 3, 2.5F, 2, 1.5F, 1};
    private static final float SHADE = 0.65F;
    private static final int TITLE = -1;
    private static final String FREE = "Free";
    private static final String EVERY = "Every ";
    private static final String STRUCTURE = "Structure from ";
    private static final String VANILLA = "Minecraft";
    private static final String STONE = "block/stone";
    private static final String GRASS = "block/grass_block_side";
    private static final String SNOW = "block/snow";
    private static final String WATER = "block/water_still";
    private static final int WATER_TINT = 0xFF3F76E4;
    private static final int LEAVES_BEHIND = 0xFF999999;
    // How many blocks of leaves stand on each side of the trunk, from the bottom up.
    private static final int[] ROUND_CROWN = {2, 2, 1, 1};
    private static final int[] POINTED_CROWN = {2, 1, 2, 1, 0};
    private static final int[] FLAT_CROWN = {2, 1};
    private static final int[] SMALL_CROWN = {1, 1, 0};
    private static final Pattern SOURCE = Pattern.compile("(?:Structure|Biome) from (.+)");
    private static final Rect NOWHERE = new Rect(0, 0, 0, 0);

    /** What stands on both sides of the chosen block; the trees have the wood, the tint of the leaves and the crown of the game. */
    enum Plant {
        NONE, CACTUS, FLOWERS, MUSHROOMS,
        OAK("oak", FoliageColor.getDefaultColor(), ROUND_CROWN), SWAMP_OAK("oak", 0xFF6A7039, ROUND_CROWN),
        BIRCH("birch", FoliageColor.getBirchColor(), ROUND_CROWN), DARK_OAK("dark_oak", FoliageColor.getDefaultColor(), ROUND_CROWN),
        JUNGLE("jungle", FoliageColor.getDefaultColor(), ROUND_CROWN), MANGROVE("mangrove", FoliageColor.getMangroveColor(), ROUND_CROWN),
        CHERRY("cherry", -1, ROUND_CROWN), ACACIA("acacia", 0xFFAEA42A, FLAT_CROWN),
        SPRUCE("spruce", FoliageColor.getEvergreenColor(), POINTED_CROWN);

        private final String wood;
        private final int tint;
        private final int[] crown;

        Plant() {
            this("", -1, new int[0]);
        }

        Plant(String wood, int tint, int[] crown) {
            this.wood = wood;
            this.tint = tint;
            this.crown = crown;
        }
    }

    record Land(String ground, Plant plant) {
    }

    /** Parsed once per snapshot, because a card is drawn every frame. */
    private record Card(MenuEntry entry, Rect box, boolean open) {
    }

    private record Choice(MenuEntry entry, String name, Details details, @Nullable Balance balance) {
        static Choice of(MenuEntry entry, @Nullable Amount held) {
            Details details = Details.parse(entry.lore());
            return new Choice(entry, MenuPainter.clean(entry.name()), details, Balance.of(held, Amount.of(details.price())));
        }

        boolean free() {
            return details.price().equals(FREE);
        }

        String note() {
            return details.notes().stream().findFirst().orElse("");
        }

        /** What to show in less room than the whole note needs: where it comes from. */
        String source() {
            Matcher source = SOURCE.matcher(note());
            return source.matches() ? source.group(1) : note();
        }

        /** Without "Every", as the clock beside it already says so. */
        String cooldown() {
            return repeats(details) ? pause(details) : details.cooldown();
        }
    }

    /** From the bottom up, so a low panel loses its picture before its price and its buttons never move. */
    private record Preview(Rect scene, Rect name, Rect note, Rect facts, Rect rest, Rect button) {
        static Preview of(Rect panel, boolean balance) {
            boolean tall = panel.height() >= TALL;
            boolean roomy = panel.height() >= ROOMY;
            int gap = tall ? Ui.NORMAL : roomy ? Ui.SMALL : Ui.TIGHT;
            int side = panel.width() >= 200 ? Ui.WIDE : panel.width() >= 130 ? Ui.NORMAL : Ui.SMALL;
            Rect inner = new Rect(panel.x() + side, panel.y(), panel.width() - 2 * side,
                    panel.height() - (tall ? Ui.WIDE : roomy ? Ui.NORMAL : Ui.SMALL)).intersect(panel);
            Rect button = low(inner, (tall ? Ui.Button.LARGE : Ui.Button.NORMAL).height);
            Rect rest = balance ? low(above(inner, button, gap), GLYPH) : new Rect(button.x(), button.y(), button.width(), 0);
            int factHeight = inner.width() < STACKED_BELOW ? 26 : tall ? 32 : roomy ? 20 : 16;
            Rect facts = low(above(inner, rest, gap), factHeight);
            Rect note = low(above(inner, facts, gap), panel.height() >= NOTE_FROM ? GLYPH : 0);
            Rect name = low(above(inner, note, Ui.TIGHT), NAME_HEIGHT);
            return new Preview(above(panel, name, gap), name, note, facts, rest, button);
        }
    }

    /** A price or balance with everything around its number; null when it is not surely one whole amount. */
    private record Amount(BigDecimal value, String before, String after) {
        // Three decimals can be thousands in another notation, and a letter after the number can shorten it, as in 1.2k.
        private static final Pattern NUMBER = Pattern.compile(
                "([^\\p{L}\\p{N}\\s]{0,3})(\\d{1,3}(?:,\\d{3}){1,5}|\\d{1,18})(\\.\\d{1,2})?( \\D+|[^\\p{L}\\p{N}\\s]{0,3})");

        @Nullable
        static Amount of(String text) {
            Matcher number = NUMBER.matcher(text);
            if (!number.matches()) {
                return null;
            }
            String decimals = number.group(3) == null ? "" : number.group(3);
            return new Amount(new BigDecimal(number.group(2).replace(",", "") + decimals), number.group(1), number.group(4));
        }

        boolean one() {
            return value.compareTo(BigDecimal.ONE) == 0;
        }

        boolean sameUnit(Amount other) {
            return before.equals(other.before) && (after.equals(other.after)
                    || one() && other.after.equals(after + "s") || other.one() && after.equals(other.after + "s"));
        }
    }

    /** What a teleport leaves the player with, or how much there is too little. */
    private record Balance(boolean enough, String before, String number, String after) {
        @Nullable
        static Balance of(@Nullable Amount held, @Nullable Amount price) {
            if (held == null || price == null || !held.sameUnit(price)) {
                return null;
            }
            BigDecimal rest = held.value().subtract(price.value());
            BigDecimal size = rest.abs();
            boolean one = size.compareTo(BigDecimal.ONE) == 0;
            // The server only sent these two forms of its unit, so another form is left out rather than guessed.
            String after = Stream.of(held, price).filter(amount -> amount.one() == one).map(Amount::after).findFirst().orElse("");
            return new Balance(rest.signum() >= 0, held.before(), String.format(Locale.ROOT, "%,." + size.scale() + "f", size), after);
        }

        List<String> labels() {
            String amount = before + number;
            return enough ? List.of("You keep " + amount + after, "You keep " + amount, "Keep " + amount)
                    : List.of("You need " + amount + " more" + after, "Need " + amount + " more", amount + " short");
        }
    }

    private final Map<Integer, MenuEntry> slots = new HashMap<>();
    private final Map<Integer, Rect> buttons = new LinkedHashMap<>();
    private final Map<Integer, List<String>> names = new HashMap<>();
    private List<Card> cards = List.of();
    private String title = "";
    private Rect panel = NOWHERE;
    private Rect heading = NOWHERE;
    private Rect field = NOWHERE;
    private Rect find = NOWHERE;
    private Rect list = NOWHERE;
    private Rect help = NOWHERE;
    private Preview preview = Preview.of(NOWHERE, false);
    private boolean confirming;
    private boolean priced = true;
    /** The only entry is a message of the server, such as "Nothing to show". */
    private boolean notice;
    private int across = 1;
    private int turned;
    @Nullable
    private Choice choice;
    @Nullable
    private Rect searchFrame;
    @Nullable
    private Font measured;

    MenuLayout arrange(Rect area, List<MenuEntry> entries, String query, int page, @Nullable MenuEntry selected, boolean armed) {
        slots.clear();
        buttons.clear();
        names.clear();
        entries.forEach(entry -> slots.put(entry.slot(), entry));
        PageFrame frame = PageFrame.of(area);
        Rect body = frame.body().intersect(area);
        int gap = frame.size().gap;
        Rect left = new Rect(body.x(), body.y(), Math.max(0, body.width() - gap) * LEFT_SHARE / SHARE_SUM, body.height());
        int panelX = Math.min(body.right(), left.right() + gap);
        panel = new Rect(panelX, body.y(), body.right() - panelX, body.height());
        placeLeft(left, frame);
        place(BACK, frame.back().intersect(area));
        Rect pager = frame.pager();
        int helpX = frame.back().right() + gap;
        help = new Rect(helpX, frame.foot().y(), pager.x() - gap - helpX, frame.foot().height()).intersect(area);

        List<MenuEntry> all = entries.stream().filter(entry -> entry.slot() < LIST_SLOTS).toList();
        List<MenuEntry> found = matching(all, query);
        title = title(all);
        notice = all.size() == 1 && !teleports(all.getFirst());
        int columns = Math.clamp((list.width() + Ui.SMALL) / (LEAST_CARD_WIDTH + Ui.SMALL), 1, MOST_COLUMNS);
        int rows = list.height() >= 3 * CARD_HEIGHT + 2 * Ui.SMALL ? 3 : list.height() >= 2 * LOW_CARD_HEIGHT + Ui.SMALL ? 2 : 1;
        int perPage = columns * rows;
        int pages = Math.max(1, Math.ceilDiv(found.size(), perPage));
        int current = Math.clamp(page, 0, pages - 1);
        int from = current * perPage;
        cards = cards(found.subList(from, Math.min(found.size(), from + perPage)), columns, rows);
        across = columns;
        turned = current;

        MenuEntry chosen = selected != null && found.contains(selected) && teleports(selected) ? selected
                : cards.stream().filter(Card::open).map(Card::entry).findFirst().orElse(null);
        Amount held = balance();
        choice = chosen == null ? null : Choice.of(chosen, held);
        confirming = armed && chosen != null && chosen.equals(selected);
        preview = Preview.of(panel, held != null);

        if (confirming) {
            PageFrame.Answers answers = PageFrame.split(preview.button());
            // The first arrow key stops at Cancel.
            buttons.put(RtpView.CANCEL, answers.no());
            buttons.put(RtpView.CONFIRM, answers.yes());
        } else if (choice != null) {
            buttons.put(RtpView.TELEPORT, preview.button());
        }
        buttons.values().removeIf(box -> box.width() <= 0 || box.height() <= 0);
        // The first cell under the pointer wins and the arrow keys start at the first card, so the cards lead.
        List<MenuLayout.Cell> cells = new ArrayList<>();
        cards.forEach(card -> cells.add(cell(card.entry().slot(), card.box())));
        buttons.forEach((slot, box) -> cells.add(cell(slot, box)));
        boolean turns = pages > 1 || slots.containsKey(PREVIOUS) || slots.containsKey(NEXT);
        return new MenuLayout(cells, current, pages, turns ? pager : null);
    }

    /** The one that Teleport is about: the given one while it is still offered, else the first that can be chosen on this page. */
    @Nullable
    MenuEntry selected() {
        return choice == null ? null : choice.entry();
    }

    /** False when the price did not fit in the last frame; nothing is paid that the player can't see. */
    boolean priced() {
        return priced;
    }

    @Nullable
    Rect searchFrame() {
        return searchFrame;
    }

    void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed, String dimension) {
        if (font != measured) {
            names.clear();
            measured = font;
        }
        // Typing in the search field does not replay the cards, another page or mod does.
        Motion.section(List.of(turned, label(PAGE), label(MOD)));
        Painter painter = new Painter(g, font, stacks, pointed);
        painter.left();
        try (Motion.Scope in = Motion.enter(g, panel, 1)) {
            painter.preview(dimension);
        }
        painter.help();
    }

    private String label(int slot) {
        MenuEntry entry = slots.get(slot);
        return entry == null ? "" : entry.name();
    }

    /** What the narrator says; empty keeps the usual label of the item. */
    List<String> describe(int id) {
        return switch (id) {
            case RtpView.TELEPORT -> choice == null ? List.of() : describeTeleport(choice);
            case RtpView.CONFIRM -> choice == null ? List.of() : List.of(confirmLabels(choice).getFirst(), "Teleport to " + choice.name());
            case RtpView.CANCEL -> List.of("Cancel");
            default -> cards.stream().filter(card -> card.entry().slot() == id).findFirst().map(this::describeCard).orElse(List.of());
        };
    }

    private List<String> describeTeleport(Choice about) {
        List<String> lines = new ArrayList<>();
        lines.add("Teleport to " + about.name());
        lines.addAll(terms(about.details()));
        if (about.balance() != null) {
            lines.add(about.balance().labels().getFirst());
        }
        if (!about.free()) {
            lines.add("You confirm before you pay");
        }
        lines.add("Don't move during warmup");
        return lines;
    }

    private List<String> describeCard(Card card) {
        Details details = Details.parse(card.entry().lore());
        List<String> lines = new ArrayList<>();
        lines.add(MenuPainter.clean(card.entry().name()));
        if (card.entry().equals(selected())) {
            lines.add("Chosen");
        }
        lines.addAll(details.notes());
        if (card.open()) {
            lines.addAll(terms(details));
        }
        return lines;
    }

    private static List<String> terms(Details details) {
        List<String> terms = new ArrayList<>();
        terms.add("Price: " + (details.price().isEmpty() ? "unknown" : Ui.units(Icon.COIN, details.price())));
        if (!details.cooldown().isEmpty()) {
            terms.add(repeats(details) ? "Cooldown: " + pause(details) : details.cooldown());
        }
        return terms;
    }

    private static boolean repeats(Details details) {
        return details.cooldown().startsWith(EVERY);
    }

    private static String pause(Details details) {
        return RtpHub.formatTime(details.cooldown().substring(EVERY.length()));
    }

    private static List<String> confirmLabels(Choice about) {
        String price = about.details().price();
        if (price.isEmpty()) {
            return List.of("Confirm: price unknown", "Confirm", "Yes");
        }
        return about.free() ? List.of("Confirm: free", "Confirm", "Yes")
                : Stream.concat(ShopView.forms(price).stream().map(form -> "Pay " + form), Stream.of("Confirm", "Yes")).toList();
    }

    /** A tall page has a title with the filter beside it; a lower one has the filter beside the search. */
    private void placeLeft(Rect left, PageFrame frame) {
        int gap = frame.size().gap;
        int row = frame.size().foot;
        Rect top = band(left, left.y(), left.y() + row);
        int modWidth = slots.containsKey(MOD) ? Math.min(MOD_WIDTH, top.width() * 2 / 5) : 0;
        place(MOD, new Rect(top.right() - modWidth, top.y(), modWidth, top.height()));
        Rect rest = new Rect(top.x(), top.y(), top.width() - (modWidth == 0 ? 0 : modWidth + gap), top.height());
        boolean titled = left.height() >= TALL;
        heading = titled ? rest : NOWHERE;
        field = titled ? band(left, top.bottom() + gap, top.bottom() + gap + row) : rest;
        find = new Rect(field.x(), field.y(), Math.min(FIND_WIDTH, field.width()), field.height());
        searchFrame = new Rect(find.right(), field.y(), field.right() - find.right(), field.height());
        list = band(left, field.bottom() + gap, left.bottom());
    }

    /** The search of the server mixes both kinds. */
    private static String title(List<MenuEntry> all) {
        boolean structures = all.stream().anyMatch(RtpPicker::structure);
        boolean biomes = all.stream().anyMatch(entry -> entry.lore().contains("Biome from "));
        return structures == biomes ? "Destinations" : structures ? "Structures" : "Biomes";
    }

    private static boolean structure(MenuEntry entry) {
        return entry.lore().contains(STRUCTURE);
    }

    private void place(int slot, Rect box) {
        if (slots.containsKey(slot)) {
            buttons.put(slot, box);
        }
    }

    private List<Card> cards(List<MenuEntry> shown, int columns, int rows) {
        if (shown.size() == 1 && notice) {
            return list.width() == 0 || list.height() == 0 ? List.of() : List.of(new Card(shown.getFirst(), list, false));
        }
        int width = (list.width() + Ui.SMALL) / columns - Ui.SMALL;
        int height = (list.height() + Ui.SMALL) / rows - Ui.SMALL;
        List<Card> placed = new ArrayList<>();
        for (int i = 0; i < shown.size() && width > 0 && height > 0; i++) {
            Rect box = new Rect(list.x() + i % columns * (width + Ui.SMALL), list.y() + i / columns * (height + Ui.SMALL), width, height);
            placed.add(new Card(shown.get(i), box, teleports(shown.get(i))));
        }
        return List.copyOf(placed);
    }

    @Nullable
    private Amount balance() {
        MenuEntry page = slots.get(PAGE);
        String label = "Balance: ";
        return page == null ? null : page.lore().lines().map(MenuPainter::clean).filter(line -> line.startsWith(label)).findFirst()
                .map(line -> Amount.of(line.substring(label.length()))).orElse(null);
    }

    private static List<MenuEntry> matching(List<MenuEntry> destinations, String query) {
        if (query.isBlank()) {
            return destinations;
        }
        String[] terms = query.toLowerCase(Locale.ROOT).strip().split("\\s+");
        return destinations.stream().filter(entry -> {
            String text = (entry.name() + "\n" + entry.lore()).toLowerCase(Locale.ROOT);
            return Stream.of(terms).allMatch(text::contains);
        }).toList();
    }

    private static boolean teleports(MenuEntry entry) {
        return Details.parse(entry.lore()).action().equals("Teleport");
    }

    private static MenuLayout.Cell cell(int slot, Rect box) {
        return new MenuLayout.Cell(slot, box.x(), box.y(), box.width(), box.height());
    }

    static String floor(Scenery.Kind kind) {
        return switch (kind) {
            case OVERWORLD -> GRASS;
            case NETHER -> "block/crimson_nylium_side";
            case END -> "block/end_stone";
            case OTHER -> STONE;
        };
    }

    /** The surface of a biome of the game; null for one below the ground, in another dimension or of a mod. */
    @Nullable
    static Land land(MenuEntry destination) {
        return switch (!structure(destination) && vanilla(destination) ? MenuPainter.clean(destination.name()) : "") {
            case "Forest", "Flower Forest", "Windswept Forest" -> new Land(GRASS, Plant.OAK);
            case "Birch Forest", "Old Growth Birch Forest" -> new Land(GRASS, Plant.BIRCH);
            case "Dark Forest" -> new Land(GRASS, Plant.DARK_OAK);
            case "Cherry Grove" -> new Land(GRASS, Plant.CHERRY);
            case "Jungle", "Sparse Jungle", "Bamboo Jungle" -> new Land(GRASS, Plant.JUNGLE);
            case "Savanna", "Savanna Plateau", "Windswept Savanna" -> new Land(GRASS, Plant.ACACIA);
            case "Swamp" -> new Land(GRASS, Plant.SWAMP_OAK);
            case "Mangrove Swamp" -> new Land("block/mud", Plant.MANGROVE);
            case "Taiga", "Windswept Hills" -> new Land(GRASS, Plant.SPRUCE);
            case "Old Growth Pine Taiga", "Old Growth Spruce Taiga" -> new Land("block/podzol_side", Plant.SPRUCE);
            case "Snowy Plains", "Snowy Taiga", "Grove" -> new Land("block/grass_block_snow", Plant.SPRUCE);
            case "Snowy Slopes", "Snowy Beach", "Ice Spikes", "Frozen Peaks", "Jagged Peaks" -> new Land(SNOW, Plant.NONE);
            case "Plains", "Sunflower Plains", "Meadow" -> new Land(GRASS, Plant.FLOWERS);
            case "Mushroom Fields" -> new Land("block/mycelium_side", Plant.MUSHROOMS);
            case "Desert" -> new Land("block/sand", Plant.CACTUS);
            case "Beach" -> new Land("block/sand", Plant.NONE);
            case "Badlands", "Eroded Badlands" -> new Land("block/red_sand", Plant.CACTUS);
            case "Wooded Badlands" -> new Land("block/coarse_dirt", Plant.OAK);
            case "Stony Shore", "Stony Peaks" -> new Land(STONE, Plant.NONE);
            case "Windswept Gravelly Hills" -> new Land("block/gravel", Plant.NONE);
            case "Ocean", "Deep Ocean", "Cold Ocean", "Deep Cold Ocean", "Lukewarm Ocean", "Deep Lukewarm Ocean", "Warm Ocean", "River" ->
                    new Land(WATER, Plant.NONE);
            case "Frozen Ocean", "Deep Frozen Ocean", "Frozen River" -> new Land("block/ice", Plant.NONE);
            default -> null;
        };
    }

    private static boolean vanilla(MenuEntry destination) {
        return destination.lore().lines().map(MenuPainter::clean).map(SOURCE::matcher)
                .anyMatch(source -> source.matches() && source.group(1).equals(VANILLA));
    }

    /** What a destination of the game is built of or in. One of a mod can have the same name, so that always shows the block of its icon. */
    static String wall(MenuEntry destination, ItemStack icon) {
        return switch (vanilla(destination) ? MenuPainter.clean(destination.name()) : "") {
            case "Dripstone Caves" -> "block/dripstone_block";
            case "Lush Caves" -> "block/moss_block";
            case "Deep Dark" -> "block/sculk";
            case "Nether Wastes" -> "block/netherrack";
            case "Crimson Forest" -> "block/nether_wart_block";
            case "Warped Forest" -> "block/warped_wart_block";
            case "Soul Sand Valley" -> "block/soul_sand";
            case "Basalt Deltas" -> "block/basalt_side";
            case "The End", "End Highlands", "End Midlands", "End Barrens", "Small End Islands" -> "block/end_stone";
            case "Ancient City" -> "block/deepslate_bricks";
            case "Bastion Remnant", "Ruined Portal Nether" -> "block/polished_blackstone_bricks";
            case "Buried Treasure" -> "block/sand";
            case "Desert Pyramid", "Ocean Ruin Warm", "Village Desert" -> "block/sandstone";
            case "End City" -> "block/purpur_block";
            case "Fortress" -> "block/nether_bricks";
            case "Igloo" -> "block/packed_ice";
            case "Jungle Pyramid" -> "block/mossy_cobblestone";
            case "Mansion", "Mineshaft Mesa", "Pillager Outpost" -> "block/dark_oak_planks";
            case "Mineshaft", "Village Plains" -> "block/oak_planks";
            case "Monument" -> "block/prismarine_bricks";
            case "Nether Fossil" -> "block/soul_sand";
            case "Ocean Ruin Cold", "Stronghold", "Ruined Portal", "Ruined Portal Desert", "Ruined Portal Jungle", "Ruined Portal Mountain",
                    "Ruined Portal Ocean", "Ruined Portal Swamp" -> "block/stone_bricks";
            case "Shipwreck", "Shipwreck Beached", "Swamp Hut", "Village Snowy", "Village Taiga" -> "block/spruce_planks";
            case "Trail Ruins" -> "block/mud_bricks";
            case "Trial Chambers" -> "block/tuff_bricks";
            case "Village Savanna" -> "block/acacia_planks";
            default -> texture(wholeBlock(icon));
        };
    }

    /** Null for an item, and for a block that a wall would have holes with, such as a rail or a spawner. */
    @Nullable
    static BlockState wholeBlock(ItemStack icon) {
        BlockState state = icon.getItem() instanceof BlockItem item ? item.getBlock().defaultBlockState() : null;
        return state != null && state.isSolidRender(EmptyBlockGetter.INSTANCE, BlockPos.ZERO) ? state : null;
    }

    /** The picture of the particles when it breaks, because every model has that one, also of a mod. */
    private static String texture(@Nullable BlockState state) {
        Minecraft client = Minecraft.getInstance();
        if (state == null || client.getModelManager() == null) {
            return STONE;
        }
        ResourceLocation sprite = client.getBlockRenderer().getBlockModel(state).getParticleIcon(ModelData.EMPTY).contents().name();
        return sprite.equals(MissingTextureAtlasSprite.getLocation()) ? STONE : sprite.toString();
    }

    private static Rect band(Rect box, int top, int bottom) {
        return new Rect(box.x(), top, box.width(), bottom - top).intersect(box);
    }

    private static Rect low(Rect box, int height) {
        return band(box, box.bottom() - height, box.bottom());
    }

    private static Rect above(Rect box, Rect part, int gap) {
        return band(box, box.y(), part.y() - gap);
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

        void left() {
            line(title, heading, Ui.Type.TITLE, Ui.Align.LEFT, UiPalette.TEXT);
            panel(field, Ui.State.FIELD);
            if (find.width() >= 2 * GLYPH && find.height() >= 2 * GLYPH) {
                ShopArt.icon(g, Icon.FIND, find.x() + (find.width() - Icon.FIND.width()) / 2, find.y() + (find.height() - Icon.FIND.height()) / 2,
                        1, UiPalette.MUTED);
            }
            for (int i = 0; i < cards.size(); i++) {
                Card card = cards.get(i);
                try (Motion.Scope moving = Motion.card(g, card.box(), i % across + i / across, lit(card))) {
                    card(card);
                }
            }
            if (cards.isEmpty()) {
                boolean here = slots.keySet().stream().anyMatch(slot -> slot < LIST_SLOTS);
                message(list, !here ? "Nothing to show" : slots.containsKey(SEARCH) ? "Not on this page, Enter searches all"
                        : "Nothing matches your search");
            }
            button(BACK, Icon.BACK, List.of("Back"), Look.QUIET);
            mod();
        }

        void help() {
            if (choice != null) {
                List<String> hints = !priced ? List.of("Make the window larger to see the price", "Window too small")
                        : choice.free() || confirming ? List.of("Don't move during warmup", "Don't move")
                        : List.of("You confirm before you pay", "Asks to confirm", "Asks first");
                line(Ui.fitting(font, hints, help.width()), help, Ui.Align.LEFT, UiPalette.MUTED);
            }
        }

        /** A panel without a size would still draw its edges. */
        private void panel(Rect box, Ui.State state) {
            if (box.width() > 0 && box.height() > 0) {
                Ui.card(g, box, state, false);
            }
        }

        private void button(int id, @Nullable Icon icon, List<String> labels, Look look) {
            Rect box = buttons.get(id);
            if (box != null) {
                Ui.button(g, font, box, icon, labels, look, pointed == id);
            }
        }

        private void mod() {
            if (!buttons.containsKey(MOD)) {
                return;
            }
            String name = MenuPainter.clean(slots.get(MOD).name());
            String value = name.startsWith("Mod: ") ? name.substring("Mod: ".length()) : name;
            Look look = value.equals("All") ? Look.QUIET : Look.OUTLINED;
            button(MOD, null, List.of(name, value, Ui.fit(font, value, buttons.get(MOD).width() - 2 * Ui.SMALL)), look);
        }

        private boolean lit(Card card) {
            return card.open() && pointed == card.entry().slot();
        }

        private void card(Card card) {
            Rect box = card.box();
            int slot = card.entry().slot();
            boolean current = card.entry().equals(selected());
            boolean hovered = lit(card);
            Ui.card(g, box, current ? Ui.State.CHOSEN : Ui.State.PLAIN, hovered);

            boolean large = box.height() >= LARGE_CARD;
            boolean twoLines = box.height() >= TWO_LINES_FROM;
            int margin = large ? Ui.NORMAL : Ui.TIGHT;
            Rect text = low(band(box, box.y(), box.bottom() - (large ? Ui.SMALL : Ui.TIGHT)), twoLines ? NAME_HEIGHT : GLYPH);
            Rect picture = band(box, box.y() + margin, text.y() - margin);
            float scale = largest(CARD_SCALES, box.width() - 2 * Ui.SMALL, picture.height());
            int size = Math.round(ICON * scale);
            if (scale > 0) {
                int behind = current ? UiPalette.CHOSEN_FILL : hovered ? UiPalette.HOVER : UiPalette.RAISED;
                int x = box.x() + (box.width() - size) / 2;
                int y = picture.y() + (picture.height() - size) / 2;
                try (Motion.Scope tilt = Motion.lively(g, x + size / 2F, y + size / 2F, Motion.hover(box, hovered))) {
                    ShopArt.item(g, font, stacks.apply(slot), x, y, scale, card.open() || notice ? 0 : SHADE, behind);
                }
            }
            List<String> name = names.computeIfAbsent(slot,
                    id -> Ui.wrap(font, MenuPainter.clean(card.entry().name()), box.width() - 2 * Ui.SMALL, twoLines ? 2 : 1));
            lines(name, text, current ? UiPalette.CYAN : card.open() ? UiPalette.TEXT : notice ? UiPalette.MUTED : UiPalette.DISABLED);
        }

        void preview(String dimension) {
            panel(panel, Ui.State.PLAIN);
            Rect scene = preview.scene();
            if (scene.width() >= LEAST_SCENE && scene.height() >= LEAST_SCENE) {
                ResourceLocation id = ResourceLocation.tryParse(dimension);
                scene(scene, id == null ? Scenery.Kind.OTHER : Scenery.Kind.of(id));
            }
            if (choice == null) {
                message(new Rect(preview.name().x(), scene.bottom(), preview.name().width(), panel.bottom() - scene.bottom()),
                        "No destination to choose here");
                return;
            }
            name(choice.name(), preview.name());
            int noteRoom = preview.note().width();
            line(font.width(choice.note()) <= noteRoom ? choice.note() : Ui.fit(font, choice.source(), noteRoom), preview.note(),
                    Ui.Align.CENTER, UiPalette.MUTED);
            priced = facts(preview.facts());
            if (choice.balance() != null) {
                line(Ui.fitting(font, choice.balance().labels(), preview.rest().width()), preview.rest(), Ui.Align.CENTER,
                        choice.balance().enough() ? UiPalette.MUTED : UiPalette.RED);
            }
            // The balance is only as new as the menu, so the server decides; the button just does not invite.
            Look main = !priced ? Look.OFF : choice.balance() == null || choice.balance().enough() ? Look.PRIMARY : Look.QUIET;
            button(RtpView.TELEPORT, null, List.of("Teleport"), main);
            button(RtpView.CONFIRM, null, confirmLabels(choice), main);
            button(RtpView.CANCEL, null, List.of("Cancel", "No"), Look.QUIET);
        }

        /** The chosen block on the ground of its biome or on a ledge, which takes only what the block leaves. */
        private void scene(Rect area, Scenery.Kind kind) {
            int least = Math.max(LEAST_FLOOR, area.height() / LOW_FLOOR_SHARE);
            float scale = choice == null ? 0 : largest(PREVIEW_SCALES, area.width(), area.height() - least - 1);
            int size = Math.round(ICON * scale);
            int blocks = area.height() >= LARGE_FLOOR_FROM ? 2 : 1;
            int depth = Math.clamp(blocks * BLOCK, least, Math.max(least, area.height() - size - GLYPH));
            Rect air = band(area, area.y(), area.bottom() - depth);
            int side = (area.width() - size) / 2;
            ItemStack icon = choice == null ? ItemStack.EMPTY : stacks.apply(choice.entry().slot());
            Land land = choice == null ? new Land(floor(kind), Plant.NONE) : land(choice.entry());
            if (land == null) {
                ledge(area, air, wall(choice.entry(), icon), blocks, size);
            } else {
                Scenery.Kind sky = choice == null ? kind : Scenery.Kind.OVERWORLD;
                GameArt.sky(g, area, sky.skyTop, sky.skyBottom);
                if (side >= BACKDROP_SIDE && air.height() >= BACKDROP_ROWS * BLOCK) {
                    plants(land.plant(), new Rect(air.x(), air.y(), side, air.height()),
                            new Rect(air.right() - side, air.y(), side, air.height()));
                }
                tinted(land.ground().equals(WATER) ? WATER_TINT : -1, () -> GameArt.tiles(g, low(area, depth), land.ground(), blocks));
            }
            if (scale > 0) {
                ShopArt.item(g, font, icon, area.x() + side, air.bottom() + 1 - size, scale, 0, 0);
            }
        }

        /** One wall of whole blocks; what stays light below the shade is the ledge. */
        private void ledge(Rect area, Rect shaded, String block, int blocks, int size) {
            GameArt.tiles(g, area, block, blocks, area.x(), shaded.bottom());
            g.fill(shaded.x(), shaded.y(), shaded.right(), shaded.bottom(), MenuPainter.alpha(UiPalette.BACKDROP, WALL_SHADE));
            int x = area.x() + area.width() / 2;
            int y = shaded.bottom() + 1 - size / 2;
            int radius = Math.min(size, Math.min(area.width() / 2, Math.min(y - area.y(), area.bottom() - y)));
            if (radius > 0) {
                // The item covers the bright middle, and one glow is too faint around it.
                ShopArt.glow(g, x, y, radius, UiPalette.TEXT);
                ShopArt.glow(g, x, y, radius, UiPalette.TEXT);
            }
        }

        private void plants(Plant plant, Rect left, Rect right) {
            switch (plant) {
                case NONE -> {
                }
                case CACTUS -> {
                    column(left, 3, "block/cactus_side");
                    column(right, 2, "block/cactus_side");
                }
                case FLOWERS -> {
                    column(left, 1, "block/poppy");
                    column(right, 1, "block/dandelion");
                }
                case MUSHROOMS -> {
                    column(left, 1, "block/red_mushroom");
                    column(right, 1, "block/brown_mushroom");
                }
                default -> {
                    boolean large = left.width() >= 5 * BLOCK && left.height() >= (plant.crown.length + 2) * BLOCK;
                    tree(left, plant, large ? plant.crown : SMALL_CROWN, LONGEST_TRUNK);
                    tree(right, plant, SMALL_CROWN, LONGEST_TRUNK - 1);
                }
            }
        }

        /** In the middle of its room, and only when the whole crown fits. */
        private void tree(Rect room, Plant plant, int[] crown, int longest) {
            if (room.width() < (2 * crown[0] + 1) * BLOCK) {
                return;
            }
            int trunk = Math.min(longest, room.height() / BLOCK - crown.length);
            column(room, trunk, "block/" + plant.wood + "_log");
            // Darker leaves half a block further, so the sky does not show through the holes.
            tinted(FastColor.ARGB32.multiply(plant.tint, LEAVES_BEHIND), () -> crown(room, plant, crown, trunk, BLOCK / 2));
            tinted(plant.tint, () -> crown(room, plant, crown, trunk, 0));
        }

        private void crown(Rect room, Plant plant, int[] crown, int trunk, int shift) {
            int x = room.x() + (room.width() - BLOCK) / 2;
            for (int row = 0; row < crown.length; row++) {
                Rect leaves = new Rect(x - crown[row] * BLOCK, room.bottom() - (trunk + row + 1) * BLOCK, (2 * crown[row] + 1) * BLOCK, BLOCK);
                GameArt.tiles(g, leaves, "block/" + plant.wood + "_leaves", 1, x + shift, leaves.y() + shift);
            }
        }

        private void column(Rect room, int height, String texture) {
            int tall = height * BLOCK;
            GameArt.tiles(g, new Rect(room.x() + (room.width() - BLOCK) / 2, room.bottom() - tall, BLOCK, tall), texture, 1);
        }

        /** For the grey textures that the game colors per biome. */
        private void tinted(int color, Runnable drawing) {
            g.flush();
            RenderSystem.setShaderColor(FastColor.ARGB32.red(color) / 255F, FastColor.ARGB32.green(color) / 255F,
                    FastColor.ARGB32.blue(color) / 255F, 1);
            drawing.run();
            g.flush();
            RenderSystem.setShaderColor(1, 1, 1, 1);
        }

        /** The first scale at which an item fits, else 0. */
        private static float largest(float[] largestFirst, int width, int height) {
            for (float scale : largestFirst) {
                int size = Math.round(ICON * scale);
                if (size <= width && size <= height) {
                    return scale;
                }
            }
            return 0;
        }

        private void name(String value, Rect box) {
            if (Ui.Type.TITLE.in(font, value, box.width()) > 1) {
                line(value, box, Ui.Type.TITLE, Ui.Align.CENTER, UiPalette.TEXT);
            } else {
                lines(names.computeIfAbsent(TITLE, id -> Ui.wrap(font, value, box.width(), 2)), box, UiPalette.TEXT);
            }
        }

        /** Whether the whole price could be shown. */
        private boolean facts(Rect box) {
            String price = choice.details().price();
            boolean unknown = price.isEmpty();
            boolean paid = !unknown && !choice.free();
            Rect first = box;
            if (!choice.cooldown().isEmpty()) {
                int width = (box.width() - Ui.SMALL) / 2;
                int height = (box.height() - Ui.TIGHT) / 2;
                boolean stacked = box.width() < STACKED_BELOW;
                first = stacked ? band(box, box.y(), box.y() + height) : new Rect(box.x(), box.y(), width, box.height());
                Rect inner = fact(stacked ? low(box, height) : new Rect(box.right() - width, box.y(), width, box.height()));
                String pause = Ui.fitting(font, List.of(choice.cooldown()), inner.width() - Icon.CLOCK.width() - Ui.SMALL);
                if (!pause.isEmpty() && inner.height() >= GLYPH) {
                    int x = inner.x() + (inner.width() - ShopArt.chipWidth(font, Icon.CLOCK, pause)) / 2;
                    ShopArt.chip(g, font, Icon.CLOCK, pause, x, inner.y() + (inner.height() - GLYPH + 1) / 2, UiPalette.MUTED);
                }
            }
            Rect inner = fact(first);
            Ui.Type type = first.height() >= 20 ? Ui.Type.TITLE : Ui.Type.BODY;
            if (inner.height() < GLYPH) {
                return false;
            }
            return paid ? Ui.amountExact(g, font, ShopView.forms(price), inner, type, Ui.Align.CENTER, UiPalette.GOLD)
                    : Ui.number(g, font, unknown ? List.of("Price unknown", "Unknown") : List.of(price), inner, unknown ? Ui.Type.BODY : type,
                            Ui.Align.CENTER, unknown ? UiPalette.MUTED : UiPalette.TEXT);
        }

        private Rect fact(Rect box) {
            if (box.width() > 2 * Ui.SMALL && box.height() >= GLYPH + Ui.TIGHT) {
                ShopArt.panel(g, box, UiPalette.BACKDROP, 0);
            }
            return new Rect(box.x() + Ui.SMALL, box.y(), box.width() - 2 * Ui.SMALL, box.height());
        }

        private void message(Rect box, String value) {
            lines(Ui.wrap(font, value, box.width() - 2 * Ui.SMALL, Integer.MAX_VALUE), box, UiPalette.MUTED);
        }

        private void lines(List<String> lines, Rect box, int color) {
            int height = (lines.size() - 1) * Ui.LINE + GLYPH;
            int y = box.y() + (box.height() - height) / 2;
            for (String line : height > box.height() ? List.<String>of() : lines) {
                line(line, new Rect(box.x(), y, box.width(), GLYPH), Ui.Align.CENTER, color);
                y += Ui.LINE;
            }
        }

        private void line(String value, Rect box, Ui.Align align, int color) {
            line(value, box, Ui.Type.BODY, align, color);
        }

        private void line(String value, Rect box, Ui.Type type, Ui.Align align, int color) {
            if (!value.isEmpty() && box.height() >= GLYPH) {
                Ui.text(g, font, value, box, type, align, color);
            }
        }
    }
}
