package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuPainter.Details;
import java.util.List;
import java.util.Set;
import java.util.function.IntFunction;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** Random Teleport: its hub and its pickers. Only a free teleport that the player chose goes without its own confirm button. */
final class RtpView implements MenuView {
    static final int CONFIRM = FIRST_VIRTUAL;
    static final int CANCEL = FIRST_VIRTUAL + 1;
    static final int TELEPORT = FIRST_VIRTUAL + 2;
    static final int SETTLE_MILLIS = 500;

    private static final int NOTHING = -1;
    private static final int BACK = 45;
    private static final int PREVIOUS = 48;
    private static final int PAGE = 49;
    private static final int NEXT = 50;
    private static final int MOD = 52;
    private static final Set<Integer> HUB_LINKS = Set.of(RtpHub.BIOMES, RtpHub.STRUCTURES, RtpHub.SEARCH);
    private static final Set<Integer> PICKER_LINKS = Set.of(BACK, MOD);
    private static final String FREE = "Free";
    private static final MenuLayout EMPTY = new MenuLayout(List.of(), 0, 1, null);

    private enum Mode {
        NONE, HUB, PICKER
    }

    /** A server page that was asked for: the page label before it, the local page to keep until then and the one to open. */
    private record Crossing(String from, int kept, int landing) {
    }

    private final Supplier<String> dimension;
    private final LongSupplier clock;
    private final RtpHub hub;
    private final RtpPicker picker = new RtpPicker();
    private List<MenuEntry> entries = List.of();
    private String query = "";
    private Mode mode = Mode.NONE;
    private MenuLayout layout = EMPTY;
    @Nullable
    private Crossing crossing;
    @Nullable
    private MenuEntry selected;
    // The picker shows a first destination by itself, which is no choice of the player.
    private boolean chosen;
    @Nullable
    private MenuEntry armed;
    private long askedAt;

    RtpView() {
        this(RtpView::currentDimension, Util::getMillis);
    }

    RtpView(Supplier<String> dimension, LongSupplier clock) {
        this.dimension = dimension;
        this.clock = clock;
        hub = new RtpHub(clock);
    }

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> entries, String query, int page) {
        List<MenuEntry> visible = entries.stream().filter(entry -> entry.role() != MenuKind.Role.HIDDEN).toList();
        if (!visible.equals(this.entries) || !query.equals(this.query)) {
            armed = null;
        }
        if (!query.equals(this.query)) {
            crossing = null;
        }
        this.entries = visible;
        this.query = query;
        mode = mode();
        if (mode != Mode.PICKER) {
            selected = null;
            chosen = false;
            crossing = null;
        }
        layout = switch (mode) {
            case HUB -> hub.arrange(area, visible, armed != null);
            case PICKER -> picker(area, page(page));
            case NONE -> {
                armed = null;
                yield EMPTY;
            }
        };
        return layout;
    }

    @Override
    @Nullable
    public Rect searchFrame() {
        return mode == Mode.PICKER ? picker.searchFrame() : null;
    }

    @Override
    public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        switch (mode) {
            case HUB -> hub.draw(g, font, pointed, dimension.get());
            case PICKER -> picker.draw(g, font, stacks, pointed, dimension.get());
            case NONE -> {
            }
        }
    }

    @Override
    public int press(int slot, int button, boolean shift) {
        boolean turns = slot != NOTHING && (slot == serverPage(true) || slot == serverPage(false));
        if (shift || button != 0 && button != 1 || !turns && !hasCell(slot)) {
            return NOTHING;
        }
        if (turns || (mode == Mode.HUB ? HUB_LINKS : PICKER_LINKS).contains(slot)) {
            armed = null;
            crossing = null;
            chosen = false;
            if (turns) {
                cross(slot == NEXT ? 0 : Integer.MAX_VALUE);
            }
            return slot;
        }
        return button == 0 ? pressTeleport(slot) : NOTHING;
    }

    @Override
    public int serverPage(boolean next) {
        int slot = next ? NEXT : PREVIOUS;
        return mode == Mode.PICKER && entry(slot) != null ? slot : NOTHING;
    }

    @Override
    public void reset() {
        armed = null;
    }

    /** Nothing else is about the question, so no arrow key leads away from it. */
    @Override
    public boolean focusable(int id) {
        return armed == null || id == CONFIRM || id == CANCEL;
    }

    @Override
    public List<String> describe(int id, IntFunction<ItemStack> stacks) {
        return switch (mode) {
            case HUB -> hub.describe(id);
            case PICKER -> picker.describe(id);
            case NONE -> List.of();
        };
    }

    private int pressTeleport(int slot) {
        MenuEntry confirmed = armed;
        if (slot == CONFIRM || slot == CANCEL) {
            // The answers stand where the teleport button was, so the rest of a double click must not press them.
            long now = clock.getAsLong();
            boolean early = now - askedAt < SETTLE_MILLIS;
            askedAt = now;
            if (early || slot == CONFIRM && !(mode == Mode.HUB ? hub.open() : picker.priced())) {
                return NOTHING;
            }
        }
        armed = null;
        return switch (slot) {
            case CONFIRM -> confirmed == null ? NOTHING : confirmed.slot();
            case CANCEL -> NOTHING;
            case TELEPORT -> selected == null || !picker.priced() ? NOTHING : teleport(selected, chosen);
            default -> choose(entry(slot));
        };
    }

    private int choose(@Nullable MenuEntry pressed) {
        if (pressed == null || !Details.parse(pressed.lore()).action().equals("Teleport")) {
            return NOTHING;
        }
        if (mode == Mode.HUB) {
            return hub.open() ? teleport(pressed, true) : NOTHING;
        }
        selected = pressed;
        chosen = true;
        return NOTHING;
    }

    private int teleport(MenuEntry entry, boolean meant) {
        if (meant && Details.parse(entry.lore()).price().equals(FREE)) {
            return entry.slot();
        }
        armed = entry;
        askedAt = clock.getAsLong();
        return NOTHING;
    }

    // The server redraws the same container, so only its page label tells when the other page is there.
    private void cross(int landing) {
        MenuEntry label = entry(PAGE);
        if (label != null) {
            crossing = new Crossing(label.name(), layout.page(), landing);
        }
    }

    private int page(int asked) {
        if (crossing == null) {
            return asked;
        }
        MenuEntry label = entry(PAGE);
        if (label != null && !label.name().equals(crossing.from())) {
            int landing = crossing.landing();
            crossing = null;
            return landing;
        }
        // The menu asks for the first page once it has sent the click, but until the answer the old one is still shown.
        if (asked == 0 && crossing.kept() > 0) {
            int kept = crossing.kept();
            crossing = new Crossing(crossing.from(), 0, crossing.landing());
            return kept;
        }
        // A player who turns a page here no longer waits for the other one.
        if (asked != layout.page()) {
            crossing = null;
        }
        return asked;
    }

    private MenuLayout picker(Rect area, int page) {
        selected = selected == null ? null : sameDestination(selected);
        MenuLayout shown = picker.arrange(area, entries, query, page, selected, armed != null);
        if (armed != null && (shown.page() != layout.page() || !armed.equals(picker.selected()))) {
            armed = null;
            shown = picker.arrange(area, entries, query, shown.page(), selected, false);
        }
        MenuEntry previewed = picker.selected();
        chosen &= previewed != null && previewed.equals(selected);
        selected = previewed;
        return shown;
    }

    // A new price keeps the choice; another destination in the same slot does not, nor its namesake from another mod.
    @Nullable
    private MenuEntry sameDestination(MenuEntry before) {
        MenuEntry now = entry(before.slot());
        return now != null && now.name().equals(before.name()) && notes(now).equals(notes(before)) ? now : null;
    }

    private static List<String> notes(MenuEntry entry) {
        return Details.parse(entry.lore()).notes();
    }

    private Mode mode() {
        if (named(BACK, "Back")) {
            return Mode.PICKER;
        }
        return entry(BACK) == null && named(RtpHub.BIOMES, "Biomes") && named(RtpHub.STRUCTURES, "Structures") ? Mode.HUB : Mode.NONE;
    }

    private boolean named(int slot, String name) {
        MenuEntry entry = entry(slot);
        return entry != null && MenuPainter.clean(entry.name()).equals(name);
    }

    @Nullable
    private MenuEntry entry(int slot) {
        return entries.stream().filter(entry -> entry.slot() == slot).findFirst().orElse(null);
    }

    private boolean hasCell(int slot) {
        return layout.cells().stream().anyMatch(cell -> cell.slot() == slot);
    }

    private static String currentDimension() {
        ClientLevel level = Minecraft.getInstance().level;
        return level == null ? "" : level.dimension().location().toString();
    }
}
