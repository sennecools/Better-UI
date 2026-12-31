package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuPainter.Details;
import com.senne.betterui.MenuPainter.Status;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopArt.Look;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

/** The first RTP page: the land you leave with the random teleport below it, and a card for each kind of place to choose. */
final class RtpHub {
    static final int RANDOM = 20;
    static final int BIOMES = 22;
    static final int STRUCTURES = 24;
    static final int SEARCH = 40;
    static final int FLIGHT_MILLIS = 200;
    private static final int STATUS = 4;

    private static final int GLYPH = 8;
    private static final int ITEM = 16;
    private static final int LARGE_FROM = 300;
    private static final int HINT_FROM = 140;
    private static final int LEFT_SHARE = 408;
    private static final int SHARE_SUM = 637;
    private static final int BESIDE_FROM = 300;
    private static final int STACKED_FROM = 2 * GLYPH + Ui.SMALL;
    private static final int ROW_PITCH = 18;
    private static final int LEAST_HEAP = 25;
    private static final int ROOMY_CARD = 120;
    private static final int LARGE_NAME_FROM = 100;
    private static final int CARD_ROW = GLYPH + Ui.TIGHT;
    private static final int GLOW = 60;

    // The measures of the landscape in the sketch, which scale with its real size.
    private static final int SCENE_WIDTH = 408;
    private static final int SCENE_HEIGHT = 196;
    private static final int LEAST_SCENE = 44;
    private static final int ROOMY_SCENE = 120;
    private static final int HEAD_X = 52;
    private static final int PEARL_X = 318;
    private static final int QUESTION_X = 336;
    private static final int HEAD = 12;
    private static final int MOST_DOTS = 22;
    private static final int DOT_PITCH = 12;
    private static final int DOT = 0xE6E8FFF8;
    private static final int PLATE = 0xBE;

    private static final String FREE = "Free";
    private static final String EVERY = "Every ";
    private static final String READY_IN = "Ready in ";
    private static final String FROM = "from ";
    private static final String FROM_FREE = FROM + "free";
    private static final String UNKNOWN_PRICE = "Price unknown";
    private static final String CONFIRMS = "You confirm before you pay";
    private static final String STAND_STILL = "Don't move while you teleport";
    private static final Pattern MONEY = Pattern.compile("([^\\d\\s.,-]{0,3})(\\d{1,3}(?:,\\d{3})+|\\d{1,18})(\\.\\d{1,2})?( \\D+)?");
    private static final Pattern WHOLE_MINUTES = Pattern.compile("\\d+m");

    // Decoration, the two at the back first; not a promise of what is on offer.
    private static final List<ItemStack> BIOME_BLOCKS = stacks(Items.GRASS_BLOCK, Items.SAND, Items.SNOW_BLOCK, Items.PODZOL,
            Items.MYCELIUM, Items.RED_SAND);
    private static final List<ItemStack> STRUCTURE_BLOCKS = stacks(Items.CHISELED_STONE_BRICKS, Items.SCULK_CATALYST,
            Items.PRISMARINE_BRICKS, Items.HAY_BLOCK, Items.CRYING_OBSIDIAN, Items.MOSSY_COBBLESTONE);
    private static final ItemStack PEARL = new ItemStack(Items.ENDER_PEARL);

    /** What one item says. Its price and cooldown are empty when the server sends none, as older servers do for the cards. */
    private record Offer(String name, String note, String price, String cooldown, boolean teleports) {
        static Offer of(MenuEntry entry) {
            Details details = Details.parse(entry.lore());
            return new Offer(MenuPainter.clean(entry.name()), String.join(" ", details.notes()), worded(details.price()), details.cooldown(),
                    details.action().equals("Teleport"));
        }

        boolean free() {
            return price.equals(FREE) || price.equals(FROM_FREE);
        }

        boolean paid() {
            return teleports && !price.equals(FREE);
        }

        /** From long to short; the amount alone, without its currency, is only for where the whole price has no room. */
        List<String> prices() {
            if (price.isEmpty()) {
                return List.of(teleports ? UNKNOWN_PRICE : "");
            }
            String amount = ShopFacts.Money.of(price.startsWith(FROM) ? price.substring(FROM.length()) : price).amount();
            return List.of(price, price.startsWith(FROM) ? FROM + amount : amount);
        }

        /** The cooldown in the words of the server, for where {@link #pause} is too wide. */
        String sentPause() {
            return cooldown.startsWith(EVERY) ? cooldown.substring(EVERY.length()) : cooldown;
        }

        String pause() {
            return formatTime(sentPause());
        }

        List<String> pauses() {
            return cooldown.startsWith(EVERY) ? List.of("Again after " + pause(), pause()) : List.of(cooldown);
        }

        Stream<String> spoken() {
            return Stream.of(price.isEmpty() ? teleports ? UNKNOWN_PRICE : "" : "Price: " + price,
                    cooldown.startsWith(EVERY) ? "Cooldown: " + pause() : cooldown);
        }
    }

    private record Places(Rect scene, Rect offer, Rect button, Rect side, Rect search, Rect biomes, Rect structures, Rect hint) {
        static Places of(Rect area) {
            boolean large = area.height() >= LARGE_FROM;
            boolean hinted = area.height() >= HINT_FROM;
            Rect hint = band(area, area.bottom() - (hinted ? GLYPH : 0), area.bottom());
            int gap = PageFrame.of(area).size().gap;
            Rect body = band(area, area.y(), hinted ? hint.y() - gap : area.bottom());
            Rect left = new Rect(body.x(), body.y(), Math.max(0, body.width() - gap) * LEFT_SHARE / SHARE_SUM, body.height());
            Rect right = new Rect(left.right() + gap, body.y(), body.right() - left.right() - gap, body.height());

            boolean beside = left.width() >= BESIDE_FROM;
            int pitch = large ? Ui.NORMAL : Ui.SMALL;
            int pad = large ? Ui.WIDE : Ui.NORMAL;
            int main = (large ? Ui.Button.LARGE : Ui.Button.NORMAL).height;
            int offerHeight = 2 * pad + main + (beside ? 0 : Ui.SMALL + Ui.LINE);
            int row = left.height() < offerHeight + pitch + Ui.Button.NORMAL.height ? 0 : main;
            Rect search = band(left, left.bottom() - row, left.bottom());
            int offerBottom = row == 0 ? left.bottom() : search.y() - pitch;
            Rect offer = band(left, offerBottom - offerHeight, offerBottom);
            Rect inner = inset(offer, pad);
            Rect button = band(inner, inner.y(), inner.y() + main);
            Rect side = band(inner, button.bottom() + Ui.SMALL, inner.bottom());
            if (beside) {
                button = new Rect(inner.x(), inner.y(), inner.width() * 55 / 100, inner.height());
                int start = button.right() + Ui.WIDE;
                side = new Rect(start, inner.y(), inner.right() - start, inner.height());
            }
            int half = Math.max(0, right.height() - pitch) / 2;
            return new Places(band(left, left.y(), offer.y() - pitch), offer, button, side, search,
                    band(right, right.y(), right.y() + half), band(right, right.bottom() - half, right.bottom()), hint);
        }
    }

    /** From the player to the pearl; 0 is the start and 1 the end. */
    private record Flight(int fromX, int fromY, int toX, int toY, int rise) {
        int x(double at) {
            return (int) Math.round(fromX + (toX - fromX) * at);
        }

        int y(double at) {
            return (int) Math.round(fromY + (toY - fromY) * at - Math.sin(Math.PI * at) * rise);
        }
    }

    private record Chips(String price, String pause) {
    }

    private final LongSupplier clock;
    private final Map<Integer, Offer> offers = new LinkedHashMap<>();
    private Places places = Places.of(new Rect(0, 0, 0, 0));
    private String balance = "";
    @Nullable
    private Status status;
    private boolean armed;
    /** False when the price of the random teleport did not fit in the last frame; nothing is paid that the player can't see. */
    private boolean priced = true;
    private boolean aimed;
    private long takeOff;

    RtpHub(LongSupplier clock) {
        this.clock = clock;
    }

    MenuLayout arrange(Rect area, List<MenuEntry> entries, boolean armed) {
        this.armed = armed;
        places = Places.of(area);
        offers.clear();
        balance = "";
        status = null;
        for (MenuEntry entry : entries) {
            switch (entry.slot()) {
                case RANDOM, BIOMES, STRUCTURES, SEARCH -> offers.put(entry.slot(), Offer.of(entry));
                case STATUS -> {
                    Details details = Details.parse(entry.lore());
                    balance = worded(details.price());
                    status = details.status();
                }
                default -> {
                }
            }
        }
        List<MenuLayout.Cell> cells = new ArrayList<>();
        if (armed) {
            PageFrame.Answers answers = PageFrame.split(places.button());
            // The first arrow key stops at Cancel.
            add(cells, RtpView.CANCEL, answers.no());
            add(cells, RtpView.CONFIRM, answers.yes());
        } else {
            place(cells, RANDOM, places.button());
        }
        place(cells, SEARCH, places.search());
        place(cells, BIOMES, places.biomes());
        place(cells, STRUCTURES, places.structures());
        return new MenuLayout(cells, 0, 1, null);
    }

    /** Whether the random teleport can be pressed: the server offers it and its cooldown is over. */
    boolean open() {
        Offer random = offers.get(RANDOM);
        return random != null && random.teleports() && !waiting() && (priced || !random.paid());
    }

    private boolean waiting() {
        return status != null && status.text().startsWith("Ready in");
    }

    /** Writes a duration of whole minutes such as {@code 3m} as {@code 3 min}; every other text stays as it is. */
    static String formatTime(String value) {
        return WHOLE_MINUTES.matcher(value).matches() ? value.substring(0, value.length() - 1) + " min" : value;
    }

    private static String statusText(Status status) {
        String text = status.text();
        return text.startsWith(READY_IN) ? READY_IN + formatTime(text.substring(READY_IN.length())) : text;
    }

    List<String> describe(int id) {
        Offer random = offers.get(RANDOM);
        Stream<String> lines = switch (id) {
            case RtpView.CONFIRM -> random == null ? Stream.empty() : Stream.of(confirmLabels(random).getFirst(), random.name());
            case RtpView.CANCEL -> Stream.of("Cancel", "Nothing is paid");
            case RANDOM -> random == null ? Stream.empty() : Stream.of(Stream.of(random.name(), waiting() ? statusText(status) : ""),
                    random.spoken(), shortage(random).stream().limit(1), Stream.of(open() && random.paid() ? CONFIRMS : ""))
                    .flatMap(part -> part);
            case BIOMES, STRUCTURES, SEARCH -> {
                Offer offer = offers.get(id);
                yield offer == null ? Stream.empty() : Stream.of(Stream.of(offer.name(), offer.note()), offer.spoken(),
                        shortage(offer).stream().limit(1)).flatMap(part -> part);
            }
            default -> Stream.empty();
        };
        return lines.filter(line -> !line.isEmpty()).toList();
    }

    void draw(GuiGraphics g, Font font, int pointed, String dimension) {
        boolean aims = pointed == RANDOM && open() && !armed;
        if (aims && !aimed) {
            takeOff = clock.getAsLong();
        }
        aimed = aims;

        Painter painter = new Painter(g, font);
        try (Motion.Scope in = Motion.enter(g, places.scene(), 0)) {
            painter.scene(places.scene(), dimension);
        }
        try (Motion.Scope in = Motion.enter(g, places.offer(), 1)) {
            painter.random(pointed);
        }
        painter.search(pointed == SEARCH);
        painter.card(places.biomes(), BIOMES, BIOME_BLOCKS, UiPalette.GREEN, pointed == BIOMES);
        painter.card(places.structures(), STRUCTURES, STRUCTURE_BLOCKS, UiPalette.CYAN, pointed == STRUCTURES);
        painter.hint(places.hint());
    }

    // The pearl rests at its goal and flies there once each time the button is pointed at.
    private double flown() {
        return aimed && ChatConfig.chatAnimations() ? Math.clamp((clock.getAsLong() - takeOff) / (double) FLIGHT_MILLIS, 0, 1) : 1;
    }

    /** A bare number counts coins; a price with its own currency stays as the server sent it. */
    private static String worded(String price) {
        String from = price.startsWith(FROM) ? FROM : "";
        return from + Ui.units(Icon.COIN, price.substring(from.length()));
    }

    /** Only when both are an amount in the same currency; "loading" or a price in words says nothing. */
    static boolean lacks(String balance, String price) {
        Matcher owned = MONEY.matcher(balance);
        Matcher asked = MONEY.matcher(price.startsWith(FROM) ? price.substring(FROM.length()) : price);
        return owned.matches() && asked.matches() && owned.group(1).equals(asked.group(1)) && sameUnit(unit(owned), unit(asked))
                && amount(owned).compareTo(amount(asked)) < 0;
    }

    private static String unit(Matcher money) {
        return money.group(4) == null ? "" : money.group(4);
    }

    private static boolean sameUnit(String one, String other) {
        return one.equals(other) || one.equals(other + "s") || other.equals(one + "s");
    }

    private static BigDecimal amount(Matcher money) {
        return new BigDecimal(money.group(2).replace(",", "") + (money.group(3) == null ? "" : money.group(3)));
    }

    private List<String> shortage(Offer offer) {
        return lacks(balance, offer.price()) ? List.of("You have only " + balance, "Only " + balance) : List.of();
    }

    private static List<String> confirmLabels(Offer offer) {
        return offer.price().isEmpty() ? List.of("Confirm: price unknown", "Confirm", "Yes")
                : List.of("Pay " + offer.price(), "Pay " + offer.prices().getLast(), "Confirm", "Yes");
    }

    private void place(List<MenuLayout.Cell> cells, int slot, Rect box) {
        if (offers.containsKey(slot)) {
            add(cells, slot, box);
        }
    }

    private static void add(List<MenuLayout.Cell> cells, int id, Rect box) {
        if (box.width() > 0 && box.height() > 0) {
            cells.add(new MenuLayout.Cell(id, box.x(), box.y(), box.width(), box.height()));
        }
    }

    private static List<ItemStack> stacks(Item... items) {
        return Stream.of(items).map(ItemStack::new).toList();
    }

    private static Rect inset(Rect box, int by) {
        return new Rect(box.x() + by, box.y() + by, box.width() - 2 * by, box.height() - 2 * by).intersect(box);
    }

    private static Rect band(Rect box, int top, int bottom) {
        return new Rect(box.x(), top, box.width(), bottom - top).intersect(box);
    }

    private static boolean touch(Rect one, Rect other) {
        Rect shared = one.intersect(other);
        return shared.width() > 0 && shared.height() > 0;
    }

    private final class Painter {
        private final GuiGraphics g;
        private final Font font;

        private Painter(GuiGraphics g, Font font) {
            this.g = g;
            this.font = font;
        }

        private void scene(Rect area, String dimension) {
            if (area.width() < LEAST_SCENE || area.height() < LEAST_SCENE) {
                return;
            }
            ResourceLocation id = ResourceLocation.tryParse(dimension);
            Scenery.Kind kind = id == null ? Scenery.Kind.OTHER : Scenery.Kind.of(id);
            Scenery.draw(g, kind, area);
            Rect plate = plate(area, LimitsView.dimensionName(dimension));

            boolean roomy = area.height() >= ROOMY_SCENE;
            int headX = area.x() + area.width() * HEAD_X / SCENE_WIDTH;
            Rect head = new Rect(headX, Scenery.ground(kind, area, headX + HEAD / 2) - HEAD, HEAD, HEAD);
            float pearlScale = roomy ? 1.5F : 1;
            int pearl = Math.round(ITEM * pearlScale);
            int pearlX = area.x() + area.width() * PEARL_X / SCENE_WIDTH;
            int pearlY = Scenery.ground(kind, area, pearlX) - pearl / 2 - (roomy ? ITEM : Ui.SMALL);
            int startX = head.right() + pearl / 2;
            int startY = head.y() + HEAD / 2;
            int rise = Math.max(0, Math.min(area.height() * 70 / SCENE_HEIGHT, Math.min(startY, pearlY) - area.y() - pearl / 2 - 2));
            Flight flight = new Flight(startX, startY, pearlX, pearlY, rise);

            together(() -> dots(flight, roomy ? 3 : 2, plate));
            if (!touch(head, plate)) {
                you(head, plate);
            }
            int question = roomy ? 2 : 1;
            int questionX = area.x() + area.width() * QUESTION_X / SCENE_WIDTH;
            int questionY = Scenery.ground(kind, area, questionX + 3 * question) - GLYPH * question - 1;
            ShopArt.text(g, font, "?", questionX, questionY, question, UiPalette.TEXT);
            double at = flown();
            ShopArt.item(g, font, PEARL, flight.x(at) - pearl / 2, flight.y(at) - pearl / 2, pearlScale, 0, 0);
        }

        // The countdown stands on the button, so it is not repeated here.
        private Rect plate(Rect area, String title) {
            boolean roomy = area.height() >= ROOMY_SCENE;
            int margin = roomy ? Ui.WIDE : Ui.SMALL;
            int padX = roomy ? Ui.NORMAL : Ui.SMALL;
            int padY = roomy ? Ui.SMALL : Ui.TIGHT;
            int room = area.width() - 2 * (margin + padX);
            float scale = roomy ? Ui.Type.TITLE.in(font, title, room) : 1;
            scale = scale == 0 ? 1 : scale;
            String name = Ui.fit(font, title, (int) (room / scale));
            String state = status == null || waiting() && offers.containsKey(RANDOM) ? "" : Ui.fit(font, statusText(status), room - 9);
            int nameHeight = (int) (GLYPH * scale);
            int width = Math.max((int) Math.ceil(font.width(name) * scale), state.isEmpty() ? 0 : font.width(state) + 9);
            Rect plate = new Rect(area.x() + margin, area.y() + margin, width + 2 * padX,
                    nameHeight + (state.isEmpty() ? 0 : Ui.SMALL + GLYPH) + 2 * padY).intersect(area);
            ShopArt.panel(g, plate, MenuPainter.alpha(UiPalette.BACKDROP, PLATE), 0);
            int x = plate.x() + padX;
            int y = plate.y() + padY;
            ShopArt.text(g, font, name, x, y, scale, UiPalette.TEXT);
            if (!state.isEmpty()) {
                int line = y + nameHeight + Ui.SMALL;
                g.fill(x, line + 1, x + 5, line + 6, status.tone().color);
                ShopArt.text(g, font, state, x + 9, line, 1, status.tone().color);
            }
            return plate;
        }

        private void dots(Flight flight, int size, Rect plate) {
            int count = Math.clamp((flight.toX() - flight.fromX()) / DOT_PITCH, 1, MOST_DOTS);
            for (int i = 0; i < count; i++) {
                Rect dot = new Rect(flight.x((double) i / count), flight.y((double) i / count), size, size);
                if (!touch(dot, plate)) {
                    fill(dot, DOT);
                }
            }
        }

        private void you(Rect head, Rect plate) {
            Minecraft client = Minecraft.getInstance();
            ShopArt.head(g, font, client.player == null ? "" : client.player.getGameProfile().getName(), head.x(), head.y(), HEAD);
            int width = font.width("You");
            Rect label = new Rect(head.x() + (HEAD - width) / 2, head.y() - GLYPH - 3, width, GLYPH);
            if (!touch(label, plate)) {
                ShopArt.text(g, font, "You", label.x(), label.y(), 1, UiPalette.TEXT);
            }
        }

        private void random(int pointed) {
            Offer random = offers.get(RANDOM);
            card(places.offer(), false);
            if (random == null) {
                return;
            }
            priced = terms(random, places.side());
            Look main = !open() ? Look.OFF : shortage(random).isEmpty() ? Look.PRIMARY : Look.QUIET;
            if (armed) {
                PageFrame.Answers answers = PageFrame.split(places.button());
                button(answers.yes(), confirmLabels(random), main, open() && pointed == RtpView.CONFIRM);
                button(answers.no(), List.of("Cancel", "No"), Look.QUIET, pointed == RtpView.CANCEL);
            } else {
                List<String> labels = waiting() ? List.of(statusText(status), status.text()) : List.of(random.name());
                button(places.button(), labels, main, open() && pointed == RANDOM);
            }
        }

        /** Whether the price, if there is one, could be shown. */
        private boolean terms(Offer offer, Rect side) {
            if (side.height() < GLYPH) {
                return false;
            }
            if (side.height() < STACKED_FROM) {
                Chips line = inLine(offer, offer.pauses(), side.width());
                if (line != null) {
                    chips(line, offer, side.x(), side.y() + (side.height() - GLYPH) / 2);
                }
                return line != null;
            }
            String price = Ui.fitting(font, offer.prices(), side.width() - priceWidth(offer, ""));
            String pause = Ui.fitting(font, offer.pauses(), side.width() - Icon.CLOCK.width() - Ui.SMALL);
            int pitch = price.isEmpty() || pause.isEmpty() ? 0 : Math.min(ROW_PITCH, side.height() - GLYPH);
            int y = side.y() + (side.height() - GLYPH - pitch) / 2;
            if (!price.isEmpty()) {
                price(offer, price, side.x(), y);
            }
            if (!pause.isEmpty()) {
                ShopArt.chip(g, font, Icon.CLOCK, pause, side.x(), y + pitch, UiPalette.MUTED);
            }
            return !price.isEmpty();
        }

        private void search(boolean hovered) {
            Offer search = offers.get(SEARCH);
            Rect row = places.search();
            int x = row.x() + Ui.NORMAL;
            int textX = x + Icon.FIND.width() + Ui.NORMAL;
            if (search == null || row.height() < GLYPH || textX > row.right()) {
                return;
            }
            try (Motion.Scope moving = Motion.card(g, row, 2, hovered)) {
                card(row, hovered);
                String label = Ui.fitting(font, Stream.of(search.note(), search.name()).filter(text -> !text.isEmpty()).toList(),
                        row.right() - Ui.SMALL - textX);
                int y = row.y() + (row.height() - GLYPH) / 2;
                ShopArt.icon(g, Icon.FIND, x, y, 1, UiPalette.CYAN);
                ShopArt.text(g, font, label, textX, y, 1, hovered ? UiPalette.TEXT : UiPalette.MUTED);
            }
        }

        // Placed from the bottom up, so a low card loses its blocks before its words.
        private void card(Rect box, int slot, List<ItemStack> blocks, int light, boolean hovered) {
            Offer offer = offers.get(slot);
            if (offer == null) {
                return;
            }
            try (Motion.Scope moving = Motion.card(g, box, slot == BIOMES ? 2 : 3, hovered)) {
                card(box, hovered);
                face(offer, box, blocks, light, hovered);
            }
        }

        private void face(Offer offer, Rect box, List<ItemStack> blocks, int light, boolean hovered) {
            boolean roomy = box.height() >= ROOMY_CARD;
            Rect inner = inset(box, roomy ? Ui.WIDE : Ui.SMALL);
            boolean priced = !offer.price().isEmpty() || !offer.cooldown().isEmpty();
            boolean oneRow = inLine(offer, List.of(offer.pause()), inner.width()) != null;
            int termsY = inner.bottom() - (priced ? oneRow ? GLYPH : GLYPH + CARD_ROW : 0);
            int bottom = priced ? termsY - (roomy ? Ui.WIDE + Ui.NORMAL : Ui.SMALL) : inner.bottom();

            int arrowRoom = Icon.RIGHT.width() + Ui.SMALL;
            int nameRoom = inner.width() - (priced ? 0 : arrowRoom);
            float scale = box.height() >= LARGE_NAME_FROM ? Ui.Type.TITLE.in(font, offer.name(), nameRoom) : 1;
            scale = scale == 0 ? 1 : scale;
            int nameHeight = (int) (GLYPH * scale);
            List<String> shortage = shortage(offer);
            String note = Ui.fitting(font, shortage.isEmpty() ? List.of(offer.note()) : shortage, inner.width());
            int noteHeight = GLYPH + (roomy ? Ui.SMALL : Ui.TIGHT);
            boolean noted = !note.isEmpty() && bottom - noteHeight - nameHeight - Ui.SMALL - inner.y() >= LEAST_HEAP;
            int nameY = bottom - (noted ? noteHeight : 0) - nameHeight;
            if (nameY < inner.y() || inner.width() < arrowRoom) {
                return;
            }

            heap(blocks, band(inner, inner.y(), nameY - Ui.SMALL), box, light, Motion.hover(box, hovered));
            ShopArt.text(g, font, Ui.fit(font, offer.name(), (int) (nameRoom / scale)), inner.x(), nameY, scale, hovered ? UiPalette.CYAN : UiPalette.TEXT);
            if (noted) {
                ShopArt.text(g, font, note, inner.x(), bottom - GLYPH, 1, shortage.isEmpty() ? UiPalette.MUTED : UiPalette.ORANGE);
            }
            int arrowX = inner.right() - Icon.RIGHT.width();
            if (!priced) {
                ShopArt.icon(g, Icon.RIGHT, arrowX, nameY + (nameHeight - Icon.RIGHT.height()) / 2, 1, UiPalette.CYAN);
                return;
            }
            if (roomy) {
                g.fill(inner.x(), termsY - 12, inner.right(), termsY - 11, UiPalette.BORDER);
            }
            if (cardTerms(offer, inner, termsY) <= arrowX - Ui.SMALL) {
                ShopArt.icon(g, Icon.RIGHT, arrowX, inner.bottom() - GLYPH, 1, UiPalette.CYAN);
            }
        }

        /** Returns the right edge of the last row, where the arrow stands if there is room. */
        private int cardTerms(Offer offer, Rect inner, int top) {
            List<String> pauses = List.of(offer.pause());
            Chips besideArrow = inLine(offer, pauses, inner.width() - Icon.RIGHT.width() - Ui.SMALL);
            Chips line = besideArrow == null ? inLine(offer, pauses, inner.width()) : besideArrow;
            if (line != null) {
                return chips(line, offer, inner.x(), top);
            }
            int right = inner.x();
            String price = Ui.fitting(font, offer.prices(), inner.width() - priceWidth(offer, ""));
            String pause = Ui.fitting(font, pauses, inner.width() - Icon.CLOCK.width() - Ui.SMALL);
            if (!price.isEmpty()) {
                price(offer, price, inner.x(), top);
            }
            if (!pause.isEmpty()) {
                right = ShopArt.chip(g, font, Icon.CLOCK, pause, inner.x(), top + CARD_ROW, UiPalette.MUTED);
            }
            return right;
        }

        private void heap(List<ItemStack> blocks, Rect room, Rect box, int light, float lit) {
            if (room.height() < LEAST_HEAP) {
                return;
            }
            int middleX = room.x() + room.width() / 2;
            int middleY = room.y() + room.height() / 2;
            int radius = Math.min(GLOW, Math.min(middleY - box.y(), box.width() / 2) - 1);
            ShopArt.glow(g, middleX, middleY, radius, light);
            try (Motion.Scope tilt = Motion.lively(g, middleX, middleY, lit)) {
                ShopArt.heap(g, font, blocks, room);
            }
        }

        private void hint(Rect strip) {
            if (strip.height() < GLYPH) {
                return;
            }
            Offer random = offers.get(RANDOM);
            List<String> shortage = random == null ? List.of() : shortage(random);
            List<String> labels = new ArrayList<>();
            if (!shortage.isEmpty()) {
                labels.add(random.name() + " costs " + random.price() + ", you have " + balance);
                labels.addAll(shortage);
            } else {
                labels.add(STAND_STILL);
                labels.add("Don't move");
            }
            String label = Ui.fitting(font, labels, strip.width());
            Ui.text(g, font, label, strip, Ui.Type.BODY, Ui.Align.RIGHT, shortage.isEmpty() ? UiPalette.TEXT : UiPalette.ORANGE);
        }

        @Nullable
        private Chips inLine(Offer offer, List<String> pauses, int room) {
            Chips line = firstFitting(offer, pauses, room);
            return line == null ? firstFitting(offer, List.of(offer.sentPause()), room) : line;
        }

        @Nullable
        private Chips firstFitting(Offer offer, List<String> pauses, int room) {
            for (String price : offer.prices()) {
                for (String pause : pauses) {
                    int width = (price.isEmpty() ? 0 : priceWidth(offer, price))
                            + (pause.isEmpty() ? 0 : ShopArt.chipWidth(font, Icon.CLOCK, pause))
                            + (price.isEmpty() || pause.isEmpty() ? 0 : Ui.NORMAL);
                    if (width <= room) {
                        return new Chips(price, pause);
                    }
                }
            }
            return null;
        }

        private int chips(Chips line, Offer offer, int x, int y) {
            int right = x;
            if (!line.price().isEmpty()) {
                right = price(offer, line.price(), x, y);
            }
            if (!line.pause().isEmpty()) {
                right = ShopArt.chip(g, font, Icon.CLOCK, line.pause(), line.price().isEmpty() ? x : right + Ui.NORMAL, y, UiPalette.MUTED);
            }
            return right;
        }

        /** Returns the right edge. Only an amount has a coin, a free teleport does not. */
        private int price(Offer offer, String shown, int x, int y) {
            if (offer.free()) {
                ShopArt.text(g, font, shown, x, y, 1, priceColor(offer));
            } else {
                ShopArt.chip(g, font, Icon.COIN, shown, x, y, priceColor(offer));
            }
            return x + priceWidth(offer, shown);
        }

        private int priceWidth(Offer offer, String shown) {
            return offer.free() ? font.width(shown) : ShopArt.chipWidth(font, Icon.COIN, shown);
        }

        private int priceColor(Offer offer) {
            return offer.price().isEmpty() ? UiPalette.MUTED : offer.free() ? UiPalette.TEXT : lacks(balance, offer.price()) ? UiPalette.RED : UiPalette.GOLD;
        }

        private void card(Rect box, boolean hovered) {
            if (box.width() > 2 && box.height() > 2) {
                Ui.card(g, box, Ui.State.PLAIN, hovered);
            }
        }

        private void button(Rect box, List<String> labels, Look look, boolean hovered) {
            if (box.width() > 2 * Ui.SMALL && box.height() >= GLYPH) {
                Ui.button(g, font, box, null, labels, look, hovered);
            }
        }

        private void fill(Rect box, int color) {
            g.fill(box.x(), box.y(), box.right(), box.bottom(), color);
        }

        // On its own every fill is a draw call; this makes the path one.
        @SuppressWarnings("deprecation")
        private void together(Runnable fills) {
            g.drawManaged(fills);
        }
    }
}
