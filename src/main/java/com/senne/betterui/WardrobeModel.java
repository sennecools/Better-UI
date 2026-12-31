package com.senne.betterui;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.IntFunction;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import org.jetbrains.annotations.Nullable;

/** The cosmetics on the open wardrobe page, the previewed one and the name they add up to. */
final class WardrobeModel {
    static final int TITLE = 0;
    static final int BADGE = 1;
    static final int NAME_GRADIENT = 2;
    static final int TRAIL = 3;
    private static final int LAST_CATEGORY = 7;
    static final int CHAT_COLOR = 8;
    static final int NAME_PLATE = 47;
    private static final String SAMPLE_MESSAGE = "Good game, everyone";
    private static final char SWATCH = '█';
    private static final String SHORTENED = "\u2026";
    private static final int FIRST_COSMETIC = 9;
    private static final int LAST_COSMETIC = 44;
    private static final int PREVIOUS_PAGE = 45;
    private static final int NEXT_PAGE = 53;
    private static final String PARTICLE = "Particle:";
    private static final String PRICE = "Price: ";
    private static final String REQUIRES = "Requires level ";
    private static final String MILESTONE = "Unlocked by reaching level ";

    enum State {
        EQUIPPED,
        OWNED,
        BUYABLE,
        LOCKED
    }

    record Item(MenuEntry entry, State state, String price, String action, boolean confirmed) {
        boolean enabled() {
            return state != State.LOCKED;
        }
    }

    private record View(int category, String previousPage, String nextPage) {
    }

    private record Worn(String name, Component style) {
    }

    record ChatSample(Component name, Optional<NamePlates.Plate> plate, Component message) {
    }

    // An empty value is a tab that is proven to have nothing equipped; a missing one has not been seen.
    private final Map<Integer, Optional<Worn>> worn = new HashMap<>();
    private List<Item> items = List.of();
    private int owned;
    private int total;
    private Optional<String> equippedTrail = Optional.empty();
    @Nullable
    private View view;
    @Nullable
    private Item selected;

    void update(List<MenuEntry> entries, int category, String query) {
        List<Item> page = page(entries);
        owned = (int) page.stream().filter(item -> item.state() == State.EQUIPPED || item.state() == State.OWNED).count();
        total = page.size();
        List<String> terms = List.of(query.toLowerCase(Locale.ROOT).strip().split("\\s+"));
        items = page.stream().filter(item -> matches(item.entry(), terms)).toList();
        equippedTrail = category == TRAIL ? equippedTrail(page, isOnlyPage(entries)) : Optional.empty();

        View next = new View(category, lore(entries, PREVIOUS_PAGE), lore(entries, NEXT_PAGE));
        Item current = selected != null && next.equals(view) ? find(selected.entry().slot()) : null;
        selected = current != null && current.entry().name().equals(selected.entry().name()) ? current : null;
        view = next;
    }

    /** The cosmetics matching the query: equipped, owned, buyable, locked, each in server order. */
    List<Item> items() {
        return items;
    }

    /** Owned cosmetics on this page, whatever the query. */
    int owned() {
        return owned;
    }

    /** All cosmetics on this page, whatever the query. */
    int total() {
        return total;
    }

    @Nullable
    Item selected() {
        return selected;
    }

    /** Selects a cosmetic without telling the server; any slot that is not listed clears the selection. */
    void preview(int slot) {
        selected = find(slot);
    }

    /** The server slot to click for the selected cosmetic, or -1 when there is nothing to do. */
    int actionSlot() {
        return selected != null && selected.enabled() ? selected.entry().slot() : -1;
    }

    /** What the open trail page proves: the equipped particle, an empty id when none is worn, or nothing. */
    Optional<String> equippedTrail() {
        return equippedTrail;
    }

    /** The particle of the pointed trail, else of the selected one, or nothing while no trail is tried on. */
    Optional<String> trail(int pointed) {
        if (view == null || view.category() != TRAIL) {
            return Optional.empty();
        }
        Item hovered = find(pointed);
        return Optional.ofNullable(hovered == null ? selected : hovered).map(shown -> particle(shown.entry()));
    }

    /** The canonical particle id of a trail, or an empty string when it names none. */
    static String particle(MenuEntry trail) {
        return particle(trail.lore().lines().findFirst().orElse(""));
    }

    /** The canonical form of a particle id, with or without the label the server puts before it. */
    static String particle(String line) {
        String cleaned = MenuPainter.clean(line);
        String id = cleaned.startsWith(PARTICLE) ? cleaned.substring(PARTICLE.length()).strip() : cleaned;
        ResourceLocation parsed = id.isEmpty() ? null : ResourceLocation.tryParse(id);
        return parsed == null ? "" : parsed.toString();
    }

    /** The open tab, or -1 while none is marked. */
    static int category(List<MenuEntry> entries, IntFunction<ItemStack> stacks) {
        return entries.stream()
                .mapToInt(MenuEntry::slot)
                .filter(slot -> slot >= TITLE && slot <= LAST_CATEGORY || slot == CHAT_COLOR || slot == NAME_PLATE)
                .filter(slot -> Boolean.TRUE.equals(stacks.apply(slot).get(DataComponents.ENCHANTMENT_GLINT_OVERRIDE)))
                .findFirst().orElse(-1);
    }

    /** The name above the player with the previewed cosmetic and whatever is known to be equipped on the other tabs. */
    PlayerStage.Tag tag(List<MenuEntry> entries, IntFunction<ItemStack> stacks, String rankPrefix, String username,
            @Nullable Component listed) {
        Map<Integer, Optional<Component>> cosmetics = cosmetics(entries, stacks);
        Component name = listed == null ? unlisted(cosmetics, rankPrefix, username)
                : dressed(HomeView.name(listed, rankPrefix, username), cosmetics, username);
        Optional<NamePlates.Plate> plate = cosmetics.containsKey(NAME_PLATE)
                ? cosmetics.get(NAME_PLATE).flatMap(sample -> plate(sample, username))
                : Optional.ofNullable(listed).flatMap(NamePlates::find);
        return new PlayerStage.Tag(name, plate.orElse(null));
    }

    /** {@link #tag} for a player who is not in the tab list. */
    Component nameplate(List<MenuEntry> entries, IntFunction<ItemStack> stacks, String rankPrefix, String username) {
        return tag(entries, stacks, rankPrefix, username, null).name();
    }

    private static Component unlisted(Map<Integer, Optional<Component>> cosmetics, String rankPrefix, String username) {
        MutableComponent labels = Component.empty();
        for (int tab : new int[]{BADGE, TITLE}) {
            on(cosmetics, tab).ifPresent(label -> labels.append(label).append(" "));
        }
        Component rank = ColoredText.parse(rankPrefix);
        Optional<Component> gradient = on(cosmetics, NAME_GRADIENT);
        if (gradient.isPresent()) {
            return Component.empty().append(rank).append(labels).append(gradient.get());
        }
        if (labels.getSiblings().isEmpty()) {
            return ColoredText.parse(rankPrefix + username);
        }
        return Component.empty().append(rank).append(labels).append(TabPlaytime.join(plainName(rankPrefix, username)));
    }

    // The tab list line is what others see, but it can lag behind the wardrobe and knows nothing of a preview.
    private static Component dressed(Component line, Map<Integer, Optional<Component>> cosmetics, String username) {
        List<TabPlaytime.Cell> cells = TabPlaytime.cells(line);
        String text = TabPlaytime.join(cells).getString();
        int at = text.lastIndexOf(username);
        // A nickname hides where the cosmetics sit, so such a line stays as it is.
        if (at < 0 || Stream.of(TITLE, BADGE, NAME_GRADIENT).noneMatch(cosmetics::containsKey)) {
            return line;
        }
        int name = text.codePointCount(0, at);
        int title = titleStart(cells, name);
        int badge = title > 1 && Character.isWhitespace(cells.get(title - 1).codePoint())
                && CosmeticBadges.known(cells.get(title - 2).codePoint()) ? title - 2 : title;
        // Replaced from the back, so the positions in front stay valid.
        if (cosmetics.containsKey(NAME_GRADIENT)) {
            List<TabPlaytime.Cell> shown = cells.subList(name, name + username.length());
            boolean graded = shown.stream().map(cell -> cell.style().getColor()).distinct().count() > 1;
            // Live rank formats reset the colour before the name, and a one-colour name has no gradient to remove.
            replace(cells, name, name + username.length(), on(cosmetics, NAME_GRADIENT).map(TabPlaytime::cells)
                    .orElseGet(() -> graded ? TabPlaytime.cells(Component.literal(username)) : List.copyOf(shown)));
        }
        if (cosmetics.containsKey(TITLE)) {
            replace(cells, title, name, label(on(cosmetics, TITLE)));
        }
        if (cosmetics.containsKey(BADGE)) {
            replace(cells, badge, title, label(on(cosmetics, BADGE)));
        }
        return TabPlaytime.join(cells);
    }

    // The title as the world tag finds it, or one that Better-TabList had to shorten.
    private static int titleStart(List<TabPlaytime.Cell> cells, int name) {
        Component line = TabPlaytime.join(cells);
        String text = line.getString();
        int end = text.offsetByCodePoints(0, name);
        String front = text.substring(0, end).stripTrailing();
        List<RankBadges.Badge> labels = RankBadges.find(line, 0, end);
        if (!labels.isEmpty() && labels.getLast().title() && labels.getLast().end() == front.length()) {
            return text.codePointCount(0, labels.getLast().start());
        }
        if (!front.endsWith(SHORTENED)) {
            return name;
        }
        int start = front.codePointCount(0, front.length()) - 1;
        // A rank ends in a bracket and the level in a digit, and no title holds either.
        while (start > 0 && cells.get(start - 1).style().getColor() != null && cells.get(start - 1).codePoint() != ']'
                && !Character.isDigit(cells.get(start - 1).codePoint())) {
            start--;
        }
        while (Character.isWhitespace(cells.get(start).codePoint())) {
            start++;
        }
        return start;
    }

    // Without a gradient the name continues in the last colour of the prefix, so both are parsed together.
    private static List<TabPlaytime.Cell> plainName(String rankPrefix, String username) {
        List<TabPlaytime.Cell> ranked = TabPlaytime.cells(ColoredText.parse(rankPrefix + username));
        return ranked.subList(TabPlaytime.cells(ColoredText.parse(rankPrefix)).size(), ranked.size());
    }

    // A badge or title with the uncolored space behind it, or nothing.
    private static List<TabPlaytime.Cell> label(Optional<Component> cosmetic) {
        return cosmetic.map(shown -> TabPlaytime.cells(Component.empty().append(shown).append(" "))).orElse(List.of());
    }

    private static void replace(List<TabPlaytime.Cell> cells, int from, int to, List<TabPlaytime.Cell> with) {
        cells.subList(from, to).clear();
        cells.addAll(from, with);
    }

    /** The sender and a message as chat shows them with the chosen name plate and text colour. */
    ChatSample chatSample(List<MenuEntry> entries, IntFunction<ItemStack> stacks, String username) {
        Map<Integer, Optional<Component>> cosmetics = cosmetics(entries, stacks);
        return new ChatSample(on(cosmetics, NAME_GRADIENT).orElseGet(() -> Component.literal(username)),
                on(cosmetics, NAME_PLATE).flatMap(sample -> plate(sample, username)),
                on(cosmetics, CHAT_COLOR).orElseGet(() -> Component.literal(SAMPLE_MESSAGE)));
    }

    /** A plate sample on a card shows its fill and border colour as two swatches. */
    static Optional<NamePlates.Plate> plate(Component sample, String username) {
        int[] colors = swatches(sample);
        return colors.length == 2 ? Optional.of(new NamePlates.Plate(colors[0], colors[1], username)) : Optional.empty();
    }

    /** The colours of the swatch characters in a line. */
    static int[] swatches(Component line) {
        IntStream.Builder colors = IntStream.builder();
        line.visit((style, text) -> {
            if (style.getColor() != null) {
                int color = style.getColor().getValue();
                text.chars().filter(symbol -> symbol == SWATCH).forEach(symbol -> colors.add(color));
            }
            return Optional.empty();
        }, Style.EMPTY);
        return colors.build().toArray();
    }

    // The worn style of every tab seen so far, with the previewed one in place of the open tab's.
    private Map<Integer, Optional<Component>> cosmetics(List<MenuEntry> entries, IntFunction<ItemStack> stacks) {
        int category = category(entries, stacks);
        if (category >= TITLE && category <= NAME_GRADIENT || category == CHAT_COLOR || category == NAME_PLATE) {
            remember(category, entries, stacks);
        }
        Map<Integer, Optional<Component>> cosmetics = new HashMap<>();
        worn.forEach((tab, cosmetic) -> cosmetics.put(tab, cosmetic.map(Worn::style)));
        if (selected != null && view.category() == category) {
            style(stacks.apply(selected.entry().slot())).ifPresent(style -> cosmetics.put(category, Optional.of(style)));
        }
        return cosmetics;
    }

    private static Optional<Component> on(Map<Integer, Optional<Component>> cosmetics, int tab) {
        return cosmetics.getOrDefault(tab, Optional.empty());
    }

    // The equipped cosmetic can be on another page, so its absence only counts where it would be listed.
    private void remember(int category, List<MenuEntry> entries, IntFunction<ItemStack> stacks) {
        List<Item> page = page(entries);
        if (!page.isEmpty() && page.getFirst().state() == State.EQUIPPED) {
            MenuEntry equipped = page.getFirst().entry();
            style(stacks.apply(equipped.slot()))
                    .ifPresent(style -> worn.put(category, Optional.of(new Worn(equipped.name(), style))));
            return;
        }
        Optional<Worn> known = worn.get(category);
        boolean listed = known != null && known
                .filter(cosmetic -> page.stream().anyMatch(item -> item.entry().name().equals(cosmetic.name())))
                .isPresent();
        if (listed || isOnlyPage(entries) && (known != null || !page.isEmpty())) {
            worn.put(category, Optional.empty());
        }
    }

    // While slots still arrive the cards can belong to the previous tab, so a page only counts when it lists trails.
    private Optional<String> equippedTrail(List<Item> page, boolean onlyPage) {
        List<String> particles = page.stream().map(item -> particle(item.entry())).toList();
        if (particles.isEmpty() || particles.contains("")) {
            return Optional.empty();
        }
        if (page.getFirst().state() == State.EQUIPPED) {
            return Optional.of(particles.getFirst());
        }
        boolean unequipped = equippedTrail.filter(known -> known.isEmpty() || particles.contains(known)).isPresent();
        return onlyPage || unequipped ? Optional.of("") : Optional.empty();
    }

    private static boolean isOnlyPage(List<MenuEntry> entries) {
        return entries.stream().noneMatch(entry -> entry.slot() == PREVIOUS_PAGE || entry.slot() == NEXT_PAGE);
    }

    // MenuEntry keeps only plain text, so the colours come from the first lore line of the item itself.
    private static Optional<Component> style(ItemStack stack) {
        return stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines().stream().findFirst();
    }

    private static List<Item> page(List<MenuEntry> entries) {
        return entries.stream()
                .filter(entry -> entry.slot() >= FIRST_COSMETIC && entry.slot() <= LAST_COSMETIC)
                .map(WardrobeModel::item)
                .sorted(Comparator.comparing(Item::state).thenComparingInt(item -> item.entry().slot()))
                .toList();
    }

    // The server always writes the state of a cosmetic as its last lore line.
    private static Item item(MenuEntry entry) {
        List<String> lines = entry.lore().lines().map(MenuPainter::clean).toList();
        String status = lines.isEmpty() ? "" : lines.getLast();
        String price = lines.reversed().stream().filter(line -> line.startsWith(PRICE)).findFirst()
                .map(line -> line.substring(PRICE.length())).orElse("");
        if (status.startsWith("Equipped - ")) {
            return new Item(entry, State.EQUIPPED, price, "Unequip", false);
        }
        if (status.startsWith("Owned - ")) {
            return new Item(entry, State.OWNED, price, "Equip", false);
        }
        return switch (status) {
            case "Click to buy" -> new Item(entry, State.BUYABLE, price, "Buy · " + price, false);
            case "Click again to confirm" -> new Item(entry, State.BUYABLE, price, "Confirm · " + price, true);
            default -> new Item(entry, State.LOCKED, price, lockedLabel(status), false);
        };
    }

    private static String lockedLabel(String status) {
        if (status.startsWith(REQUIRES)) {
            return "Reach level " + status.substring(REQUIRES.length());
        }
        if (status.startsWith(MILESTONE)) {
            return "Unlocks at level " + status.substring(MILESTONE.length());
        }
        return status.equals("The economy is unavailable") ? "Unavailable" : status;
    }

    private static boolean matches(MenuEntry entry, List<String> terms) {
        String text = (entry.name() + "\n" + entry.lore()).toLowerCase(Locale.ROOT);
        return terms.stream().allMatch(text::contains);
    }

    private static String lore(List<MenuEntry> entries, int slot) {
        return entries.stream().filter(entry -> entry.slot() == slot).findFirst().map(MenuEntry::lore).orElse("");
    }

    @Nullable
    private Item find(int slot) {
        return items.stream().filter(item -> item.entry().slot() == slot).findFirst().orElse(null);
    }
}
