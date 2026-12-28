package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopArt.Look;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import java.util.function.IntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** The games lobby, and the choice of a player and a stake for Connect four. */
final class GamesView implements MenuView {
    static final String LOBBY = "Games";
    static final String PICKER = "Play Connect four";

    private static final int NONE = -1;
    private static final int ROWS = 6;
    private static final int VERSION = 1;
    private static final int SEND_SLOT = 53;
    private static final int TICKS = 20;
    private static final int LAST_SECONDS = 10;
    private static final String FREE_ONLY = "Free games only";
    private static final String ELLIPSIS = "...";
    private static final Pattern STAKE = Pattern.compile("stake:(\\d{1,18})");

    private static final int GLYPH = 8;
    private static final int LINE = 10;
    private static final int PAD = 4;
    private static final int LARGE_FROM = 300;
    private static final int CARD_FROM = 100;
    private static final int SWITCH = 20;
    private static final int ARROW = 11;
    private static final int LONGEST_NAME = 96;
    private static final int LEAST_TILE = 8;
    private static final int MAX_TILE_WIDTH = 160;
    private static final int MAX_TILE_HEIGHT = 104;
    private static final int UPRIGHT_WIDTH = 56;
    private static final int UPRIGHT_HEIGHT = 44;
    private static final int UPRIGHT_TEXT = 28;
    private static final int MAX_FACE = 64;
    private static final int MAX_ROW_FACE = 32;
    private static final int PICKED = 0xFF16303F;

    private enum Game {
        COINFLIP("coinflip", 20, "Coinflip", "Heads or tails, one against one", "Heads or tails"),
        RACE("race", 22, "Pig race", "Back a pig and share the pot", "Share the pot"),
        FOUR("connect4", 24, "Connect four", "Four in a row wins", "Four in a row");

        private final String act;
        private final int slot;
        private final String title;
        private final List<String> about;

        Game(String act, int slot, String title, String... about) {
            this.act = act;
            this.slot = slot;
            this.title = title;
            this.about = List.of(about);
        }
    }

    private record Item(MenuEntry entry, CompoundTag tag, String act) {
        String name() {
            return MenuPainter.clean(entry.name());
        }

        List<String> lore() {
            return entry.lore().lines().map(MenuPainter::clean).filter(line -> !line.isBlank()).toList();
        }

        int slot() {
            return entry.slot();
        }

        boolean enabled() {
            return !act.isEmpty();
        }
    }

    private record Person(Item item, String name, boolean picked) {
        // Only the server's own button for this player is a button.
        boolean enabled() {
            return item.act().equals("player:" + GameData.string(item.tag(), "id"));
        }
    }

    private record Stake(Item item, OptionalLong amount, boolean chosen) {
    }

    private record Card(Game game, @Nullable Item item, Rect area, Rect art) {
        boolean enabled() {
            return item != null && item.enabled();
        }
    }

    private record Tile(Person person, Rect area) {
    }

    private record Choice(Stake stake, Rect area) {
    }

    private record Grid(int columns, int width, int height, int face, boolean upright) {
    }

    private final IntFunction<ItemStack> stacks;
    private List<Item> items = List.of();
    @Nullable
    private Item info;
    private boolean lobby;
    private boolean large;
    private boolean knownInvites;
    private boolean heardInvites;
    private String heardRace = "";
    private String announcement = "";

    private Rect area = new Rect(0, 0, 0, 0);
    private Rect header = area;
    private Rect invites = area;
    private Rect back = area;
    private Rect previous = area;
    private Rect next = area;
    private Rect pageLabel = area;
    private Rect send = area;
    private Rect stakeLine = area;
    private List<Card> cards = List.of();
    private List<Tile> tiles = List.of();
    private List<Choice> choices = List.of();
    private Grid grid = new Grid(1, 0, 0, 0, false);
    private MenuLayout layout = new MenuLayout(List.of(), 0, 1, null);

    GamesView(IntFunction<ItemStack> stacks) {
        this.stacks = stacks;
    }

    boolean supports(String title, int rows, List<MenuEntry> entries) {
        String game = title.equals(LOBBY) ? "lobby" : title.equals(PICKER) ? "picker" : "";
        Item found = info(read(entries));
        return rows == ROWS && found != null && GameData.string(found.tag(), "game").equals(game);
    }

    /** The last news of the lobby, or what is chosen in the player choice. */
    String announcement() {
        return announcement;
    }

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> entries, String query, int page) {
        items = read(entries);
        info = info(items);
        this.area = area;
        cards = List.of();
        tiles = List.of();
        choices = List.of();
        List<Cell> cells = new ArrayList<>();
        if (info == null) {
            announcement = "";
        } else {
            lobby = GameData.string(info.tag(), "game").equals("lobby");
            large = area.height() >= LARGE_FROM && area.width() >= LARGE_FROM;
            if (lobby) {
                arrangeLobby(cells);
                hearLobby();
            } else {
                arrangePicker(cells);
                announcement = pickerNews();
            }
        }
        layout = new MenuLayout(cells, 0, 1, null);
        return layout;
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
        boolean shown = layout.cells().stream().anyMatch(cell -> cell.slot() == slot);
        boolean person = tiles.stream().anyMatch(tile -> tile.person().item().slot() == slot && !tile.person().enabled());
        return shown && !shift && !person && items.stream().anyMatch(item -> item.slot() == slot && item.enabled()) ? slot : NONE;
    }

    @Override
    public void reset() {
    }

    @Override
    public List<String> describe(int id, IntFunction<ItemStack> stacks) {
        Item item = items.stream().filter(candidate -> candidate.slot() == id).findFirst().orElse(null);
        if (item == null) {
            return List.of();
        }
        List<String> lines = new ArrayList<>();
        lines.add(item.name());
        lines.addAll(item.lore());
        if (choices.stream().anyMatch(choice -> choice.stake().item() == item && choice.stake().chosen())) {
            lines.add("Chosen");
        }
        return List.copyOf(lines);
    }

    @Override
    public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        if (info != null) {
            Painter painter = new Painter(g, UiFonts.select(font), stacks, pointed);
            if (lobby) {
                painter.lobby();
            } else {
                painter.picker();
            }
        }
    }

    private List<Item> read(List<MenuEntry> entries) {
        return entries.stream().map(entry -> {
            CompoundTag tag = GameData.read(stacks.apply(entry.slot()));
            return new Item(entry, tag, GameData.string(tag, "act"));
        }).toList();
    }

    @Nullable
    private static Item info(List<Item> items) {
        return items.stream().filter(item -> GameData.number(item.tag(), "v") == VERSION)
                .filter(item -> List.of("lobby", "picker").contains(GameData.string(item.tag(), "game")))
                .findFirst().orElse(null);
    }

    @Nullable
    private Item button(String act) {
        return items.stream().filter(item -> item.act().equals(act)).findFirst().orElse(null);
    }

    // A button that does nothing right now has no act, so only its fixed place tells which one it is.
    @Nullable
    private Item button(String act, int slot) {
        Item item = button(act);
        return item != null ? item : items.stream().filter(other -> other.slot() == slot && !other.enabled()).findFirst().orElse(null);
    }

    private void arrangeLobby(List<Cell> cells) {
        int gap = large ? 6 : PAD;
        int bar = large ? 24 : FlatButton.HEIGHT;
        header = new Rect(area.x(), area.y(), area.width(), bar);
        int invitesWidth = Math.min(area.width() / 2 + 24, large ? 170 : 146);
        invites = new Rect(area.right() - invitesWidth, area.y(), invitesWidth, bar);
        back = new Rect(area.x(), area.bottom() - bar, large ? 72 : 48, bar);
        Rect room = new Rect(area.x(), header.bottom() + gap, area.width(), back.y() - header.bottom() - 2 * gap);
        Game[] games = Game.values();
        boolean beside = (room.width() + gap) / games.length - gap >= CARD_FROM;
        List<Card> placed = new ArrayList<>();
        for (int i = 0; i < games.length; i++) {
            Item item = button(games[i].act, games[i].slot);
            Rect card = beside ? new Rect(edge(room.x(), room.width(), gap, games.length, i), room.y(), 0, room.height())
                    : new Rect(room.x(), edge(room.y(), room.height(), gap, games.length, i), room.width(), 0);
            card = beside ? new Rect(card.x(), card.y(), edge(room.x(), room.width(), gap, games.length, i + 1) - gap - card.x(), card.height())
                    : new Rect(card.x(), card.y(), card.width(), edge(room.y(), room.height(), gap, games.length, i + 1) - gap - card.y());
            Rect art = beside ? new Rect(card.x() + 1, card.y() + 1, card.width() - 2, card.height() - 2 - (large ? 70 : 50))
                    : new Rect(card.x() + 1, card.y() + 1, Math.min(64, card.width() / 3), card.height() - 2);
            placed.add(new Card(games[i], item, card, art));
            if (item != null) {
                cells.add(cell(item, card));
            }
        }
        cards = List.copyOf(placed);
        addCell(cells, button("invites"), invites);
        addCell(cells, button("back"), back);
    }

    private void arrangePicker(List<Cell> cells) {
        int gap = large ? 6 : PAD;
        int bar = large ? 24 : FlatButton.HEIGHT;
        header = new Rect(area.x(), area.y(), area.width(), refusal().isEmpty() ? bar : Math.max(bar, 2 * LINE));
        int footer = area.bottom() - bar;
        back = new Rect(area.x(), footer, large ? 72 : 48, bar);
        int turn = large ? 24 : 16;
        int label = large ? 84 : 32;
        previous = new Rect(back.right() + gap, footer, turn, bar);
        pageLabel = new Rect(previous.right(), footer, label, bar);
        next = new Rect(pageLabel.right(), footer, turn, bar);
        int sendLeft = Math.max(paged() ? next.right() + gap : back.right() + gap, area.right() - (large ? 260 : 170));
        send = new Rect(sendLeft, footer, area.right() - sendLeft, bar);

        int choiceTop = footer - gap - bar;
        stakeLine = new Rect(area.x(), choiceTop - (large ? 14 : 0), area.width(), large ? LINE : 0);
        List<Stake> stakes = stakes();
        List<Choice> placed = new ArrayList<>();
        int places = Math.max(ROWS, stakes.size());
        for (int i = 0; i < stakes.size(); i++) {
            int left = edge(area.x(), area.width(), gap, places, i);
            placed.add(new Choice(stakes.get(i), new Rect(left, choiceTop, edge(area.x(), area.width(), gap, places, i + 1) - gap - left, bar)));
        }
        choices = List.copyOf(placed);

        Rect room = new Rect(area.x(), header.bottom() + gap, area.width(), stakeLine.y() - header.bottom() - 2 * gap);
        placePeople(people(), room, large ? 4 : 2);
        cells.add(cell(info, header));
        tiles.forEach(tile -> cells.add(cell(tile.person().item(), tile.area())));
        choices.forEach(choice -> cells.add(cell(choice.stake().item(), choice.area())));
        addCell(cells, button("back"), back);
        if (paged()) {
            addCell(cells, button("prev"), previous);
            addCell(cells, button("next"), next);
        }
        addCell(cells, button("send", SEND_SLOT), send);
    }

    private void placePeople(List<Person> people, Rect room, int gap) {
        if (people.isEmpty()) {
            return;
        }
        grid = grid(people.size(), room, gap);
        int rows = Math.ceilDiv(people.size(), grid.columns());
        int left = room.x() + (room.width() - grid.columns() * (grid.width() + gap) + gap) / 2;
        int top = room.y() + Math.max(0, (room.height() - rows * (grid.height() + gap) + gap) / 2);
        List<Tile> placed = new ArrayList<>();
        for (int i = 0; i < people.size(); i++) {
            Rect tile = new Rect(left + i % grid.columns() * (grid.width() + gap), top + i / grid.columns() * (grid.height() + gap),
                    grid.width(), grid.height()).intersect(room);
            if (tile.width() > 0 && tile.height() > 0) {
                placed.add(new Tile(people.get(i), tile));
            }
        }
        tiles = List.copyOf(placed);
    }

    /** Whole names come first, then large heads, then few rows. */
    private static Grid grid(int people, Rect room, int gap) {
        Grid best = null;
        int bestScore = -1;
        for (int columns = 1; columns <= Math.min(people, 9); columns++) {
            int rows = Math.ceilDiv(people, columns);
            int width = Math.min(MAX_TILE_WIDTH, (room.width() + gap) / columns - gap);
            int height = Math.min(MAX_TILE_HEIGHT, (room.height() + gap) / rows - gap);
            boolean upright = width >= UPRIGHT_WIDTH && height >= UPRIGHT_HEIGHT;
            int face = upright ? Math.min(MAX_FACE, Math.min(height - UPRIGHT_TEXT, width - 2 * PAD))
                    : Math.min(MAX_ROW_FACE, Math.min(height, width / 3));
            face = Math.max(LEAST_TILE, face / 8 * 8);
            int nameRoom = upright ? width - 2 * PAD : width - face - 3 * PAD;
            int score = 2 * Math.clamp(nameRoom, 0, LONGEST_NAME) + face;
            if (height >= LEAST_TILE && score >= bestScore) {
                bestScore = score;
                best = new Grid(columns, width, height, face, upright);
            }
        }
        return best != null ? best : new Grid(9, Math.max(1, (room.width() + gap) / 9 - gap), LEAST_TILE, LEAST_TILE, false);
    }

    private List<Person> people() {
        return items.stream()
                .filter(item -> item != info && !GameData.string(item.tag(), "id").isBlank() && !GameData.string(item.tag(), "name").isBlank())
                .map(item -> new Person(item, MenuPainter.clean(GameData.string(item.tag(), "name")), GameData.flag(item.tag(), "picked")))
                .toList();
    }

    private List<Stake> stakes() {
        long chosen = GameData.number(info.tag(), "stake");
        List<Stake> stakes = new ArrayList<>();
        Item free = button("free");
        if (free != null) {
            stakes.add(new Stake(free, OptionalLong.of(0), chosen == 0));
        }
        for (Item item : items) {
            Matcher amount = STAKE.matcher(item.act());
            if (amount.matches()) {
                long value = Long.parseLong(amount.group(1));
                stakes.add(new Stake(item, OptionalLong.of(value), value == chosen));
            }
        }
        Item other = button("other");
        if (other != null) {
            stakes.add(new Stake(other, OptionalLong.empty(), stakes.stream().noneMatch(Stake::chosen)));
        }
        return stakes;
    }

    private String refusal() {
        return String.join(" ", info.lore().stream().filter(line -> !line.equals(FREE_ONLY)).toList());
    }

    private boolean paged() {
        return GameData.number(info.tag(), "pages") > 1 || button("prev") != null || button("next") != null;
    }

    /** From long to short; empty when the server sent no usable page. */
    private List<String> pageLabels() {
        long page = GameData.number(info.tag(), "page");
        long pages = GameData.number(info.tag(), "pages");
        return page < 0 || page >= pages ? List.of() : List.of("Page " + (page + 1) + " of " + pages, page + 1 + "/" + pages);
    }

    private int seconds() {
        return (int) Math.ceilDiv(Math.clamp(GameData.number(info.tag(), "raceTicks"), 0L, Integer.MAX_VALUE), TICKS);
    }

    /** From long to short; an unknown phase leaves the text to the server. */
    private List<String> raceStates(Item item) {
        int seconds = seconds();
        return switch (GameData.string(info.tag(), "racePhase")) {
            case "IDLE" -> List.of("No race yet, start one", "Start a race");
            case "JOINING" -> List.of("Race starts in " + seconds + " s", "Starts in " + seconds + " s", seconds + " s");
            case "CLOSING", "LOCKING" -> List.of("The race is starting", "Starting...");
            case "RUNNING" -> List.of("Racing now, " + seconds + " s to go", "Racing, " + seconds + " s", "Racing now");
            case "SETTLING" -> List.of("Photo finish...", "Photo finish");
            case "DONE" -> List.of("The race is over", "Race over");
            default -> item.lore();
        };
    }

    private String raceNews() {
        int seconds = seconds();
        return switch (GameData.string(info.tag(), "racePhase")) {
            case "JOINING" -> seconds > LAST_SECONDS ? "A pig race is open"
                    : "The pig race starts within " + LAST_SECONDS + " seconds";
            case "CLOSING", "LOCKING" -> "The pig race is starting";
            case "RUNNING" -> "The pigs are racing";
            case "SETTLING" -> "Photo finish";
            case "DONE" -> "The pig race is over";
            case "HALTED" -> "The pig race is unavailable";
            default -> "";
        };
    }

    private void hearLobby() {
        boolean on = GameData.flag(info.tag(), "invites");
        String race = raceNews();
        if (!race.equals(heardRace)) {
            heardRace = race;
            announcement = race;
        }
        if (knownInvites && on != heardInvites) {
            announcement = "Chat invites are " + (on ? "on" : "off");
        }
        knownInvites = true;
        heardInvites = on;
    }

    private String pickerNews() {
        String refusal = refusal();
        if (!refusal.isEmpty()) {
            return refusal;
        }
        if (people().isEmpty()) {
            return "Nobody else is online";
        }
        List<String> pages = pageLabels();
        return info.name() + (paged() && !pages.isEmpty() ? ". " + pages.getFirst() : "");
    }

    private static int edge(int start, int length, int gap, int count, int index) {
        return start + index * (length + gap) / count;
    }

    private static Cell cell(Item item, Rect area) {
        return new Cell(item.slot(), area.x(), area.y(), area.width(), area.height());
    }

    private static void addCell(List<Cell> cells, @Nullable Item item, Rect area) {
        if (item != null) {
            cells.add(cell(item, area));
        }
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

        void lobby() {
            Item toggle = button("invites");
            int right = toggle == null ? header.right() : invites.x() - PAD;
            heading("Games", "Play against other players", UiPalette.MUTED, right - header.x());
            if (toggle != null) {
                toggle(toggle);
            }
            cards.forEach(this::card);
            backButton();
            String hint = "Invites come in chat. Click one to join.";
            if (font.width(hint) <= area.right() - back.right() - PAD) {
                text(hint, area.right() - font.width(hint), middle(back), UiPalette.MUTED);
            }
        }

        void picker() {
            String refusal = refusal();
            heading(PICKER, refusal.isEmpty() ? info.name() : refusal, refusal.isEmpty() ? UiPalette.GOLD : UiPalette.RED, header.width());
            if (tiles.isEmpty()) {
                String nobody = "Nobody else is online";
                text(nobody, area.x() + (area.width() - font.width(nobody)) / 2, (header.bottom() + stakeLine.y() - GLYPH) / 2, UiPalette.MUTED);
            }
            tiles.forEach(this::person);
            stakes();
            backButton();
            if (paged()) {
                turn("prev", previous, Icon.LEFT);
                turn("next", next, Icon.RIGHT);
                String label = ShopArt.fitting(font, pageLabels(), pageLabel.width() - 2);
                text(label, pageLabel.x() + (pageLabel.width() - font.width(label)) / 2, middle(pageLabel), UiPalette.MUTED);
            }
            Item item = button("send", SEND_SLOT);
            if (item != null) {
                List<String> labels = item.enabled() ? List.of(item.name(), "Send request", "Send") : List.of(item.name(), "Pick first");
                ShopArt.button(g, font, send, null, labels, item.enabled() ? Look.PRIMARY : Look.OFF, hovered(item));
            }
        }

        // The menu's name makes way for a line that says more.
        private void heading(String title, String line, int color, int room) {
            float scale = large ? 2 : 1;
            int width = Math.round(font.width(title) * scale);
            boolean both = width + 2 * PAD + font.width(line) <= room;
            boolean news = !lobby && !line.isEmpty();
            if (both || !news) {
                int top = header.y() + (int) (header.height() - GLYPH * scale) / 2;
                ShopArt.text(g, font, title, header.x(), top, scale, UiPalette.TEXT);
                if (both) {
                    text(line, header.x() + width + 2 * PAD, header.y() + (header.height() + (int) (GLYPH * scale)) / 2 - GLYPH, color);
                }
                return;
            }
            List<String> lines = wrap(line, room, header.height() / LINE);
            int top = header.y() + (header.height() - lines.size() * LINE + LINE - GLYPH) / 2;
            for (int i = 0; i < lines.size(); i++) {
                text(lines.get(i), header.x(), top + i * LINE, color);
            }
        }

        private void toggle(Item item) {
            boolean on = GameData.flag(info.tag(), "invites");
            String state = on ? "On" : "Off";
            ShopArt.panel(g, invites, hovered(item) ? UiPalette.HOVER : UiPalette.RAISED, hovered(item) ? UiPalette.CYAN : 0);
            int height = Math.min(10, invites.height() - 4);
            int track = invites.right() - PAD - SWITCH;
            int top = invites.y() + (invites.height() - height) / 2;
            int stateLeft = track - PAD - font.width(state);
            g.fill(track, top, track + SWITCH, top + height, on ? UiPalette.CYAN : UiPalette.BORDER);
            int knob = on ? track + SWITCH - height + 1 : track + 1;
            g.fill(knob, top + 1, knob + height - 2, top + height - 1, UiPalette.TEXT);
            text(state, stateLeft, middle(invites), on ? UiPalette.CYAN : UiPalette.MUTED);
            int left = invites.x() + PAD;
            int room = stateLeft - PAD - left;
            String label = ShopArt.fitting(font, List.of("Chat invites", "Invites"), room - Icon.MAIL.width() - PAD);
            if (Icon.MAIL.width() <= room) {
                ShopArt.icon(g, Icon.MAIL, left, invites.y() + (invites.height() - Icon.MAIL.height()) / 2, 1, UiPalette.CYAN);
                text(label, left + Icon.MAIL.width() + PAD, middle(invites), UiPalette.TEXT);
            }
        }

        private void card(Card card) {
            Rect box = card.area();
            Rect art = card.art();
            boolean on = card.enabled();
            boolean hovered = on && hovered(card.item());
            ShopArt.panel(g, box, hovered ? UiPalette.HOVER : UiPalette.RAISED, hovered ? UiPalette.CYAN : UiPalette.BORDER);
            new GameArt(g, art).draw(card.game());
            if (!on) {
                g.fill(art.x(), art.y(), art.right(), art.bottom(), MenuPainter.alpha(UiPalette.BACKDROP, 0xB0));
            }
            boolean under = art.bottom() < box.bottom() - 1;
            int pad = large ? 8 : PAD;
            int left = under ? box.x() + pad : art.right() + pad;
            int room = box.right() - pad - left;
            float[] scales = large ? new float[] {2, 1.5F, 1} : new float[] {1};
            float scale = Math.max(1, ShopArt.scaleFor(font, card.game().title, room, scales));
            int y = under ? art.bottom() + (large ? 6 : 5) : box.y() + Math.max(1, (box.height() - 3 * LINE + 2) / 2);
            ShopArt.text(g, font, fit(card.game().title, (int) (room / scale)), left, y, scale, on ? UiPalette.TEXT : UiPalette.DISABLED);
            y += Math.round(GLYPH * scale) + (large ? 5 : under ? 3 : 2);
            int bottom = under ? box.bottom() - pad : box.bottom() - 1;
            if (!on) {
                lines(wrap(reason(card), room, Math.max(1, (bottom - y + 2) / LINE)), left, y, UiPalette.RED);
                return;
            }
            // Keeps the state clear of the arrow.
            int narrow = room - ARROW;
            int stateTop = under ? bottom - GLYPH : y + LINE;
            List<String> about = under ? wrap(card.game().about.getFirst(), room, Math.max(0, (stateTop - y) / LINE))
                    : List.of(ShopArt.fitting(font, card.game().about, narrow));
            lines(about, left, y, UiPalette.MUTED);
            text(state(card, narrow), left, stateTop, UiPalette.GOLD);
            int arrow = large ? 2 : 1;
            ShopArt.icon(g, Icon.RIGHT, box.right() - pad - Icon.RIGHT.width() * arrow, stateTop + GLYPH - Icon.RIGHT.height() * arrow, arrow,
                    UiPalette.CYAN);
        }

        private String state(Card card, int room) {
            List<String> states = card.game() == Game.RACE ? raceStates(card.item())
                    : card.game() == Game.FOUR && GameData.flag(info.tag(), "playing") ? List.of("Back to your game", "Your game")
                    : card.item().lore();
            String shown = ShopArt.fitting(font, states, room);
            return shown.isEmpty() && !states.isEmpty() ? fit(states.getFirst(), room) : shown;
        }

        private static String reason(Card card) {
            if (card.item() == null) {
                return "Not available now";
            }
            List<String> lore = card.item().lore();
            return lore.isEmpty() ? card.item().name() : String.join(" ", lore);
        }

        private void person(Tile tile) {
            Person person = tile.person();
            Rect box = tile.area();
            boolean on = person.enabled();
            boolean hovered = on && hovered(person.item());
            ShopArt.panel(g, box, person.picked() ? PICKED : hovered ? UiPalette.HOVER : UiPalette.RAISED,
                    person.picked() || hovered ? UiPalette.CYAN : 0);
            int fill = person.picked() ? PICKED : UiPalette.RAISED;
            int face = grid.face();
            int color = person.picked() ? UiPalette.CYAN : on ? UiPalette.TEXT : UiPalette.DISABLED;
            String state = person.picked() ? "Picked" : on ? "" : String.join(" ", person.item().lore());
            int stateColor = person.picked() ? UiPalette.CYAN : UiPalette.MUTED;
            if (grid.upright()) {
                int room = box.width() - 2 * PAD;
                face(person, box.x() + (box.width() - face) / 2, box.y() + (box.height() - UPRIGHT_TEXT - face) / 2 + 2, face, on, fill);
                String name = fit(person.name(), room);
                text(name, box.x() + (box.width() - font.width(name)) / 2, box.bottom() - 2 * LINE - 4, color);
                String line = fit(state, room);
                text(line, box.x() + (box.width() - font.width(line)) / 2, box.bottom() - LINE - 3, stateColor);
                return;
            }
            face(person, box.x() + PAD, box.y() + (box.height() - face) / 2, face, on, fill);
            int left = box.x() + face + 2 * PAD;
            int room = box.right() - PAD - left;
            boolean two = !state.isEmpty() && box.height() >= 2 * LINE;
            int top = box.y() + (box.height() - (two ? LINE + GLYPH : GLYPH)) / 2;
            text(fit(person.name(), room), left, top, color);
            if (two) {
                text(fit(state, room), left, top + LINE, stateColor);
            }
        }

        private void face(Person person, int x, int y, int size, boolean on, int behind) {
            if (size >= 16) {
                ShopArt.item(g, font, stacks.apply(person.item().slot()), x, y, size / 16F, on ? 0 : 0.65F, behind);
                return;
            }
            ShopArt.head(g, font, person.name(), x, y, size);
            if (!on) {
                g.fill(x, y, x + size, y + size, MenuPainter.alpha(behind, 0xA0));
            }
        }

        private void stakes() {
            Item other = button("other");
            if (large) {
                text("You each put in", stakeLine.x(), stakeLine.y(), UiPalette.TEXT);
                String limits = other == null ? "" : String.join("  ", other.lore().stream()
                        .filter(line -> line.startsWith("Min: ") || line.startsWith("Max: ")).toList());
                if (font.width(limits) + font.width("You each put in") + 2 * PAD <= stakeLine.width()) {
                    text(limits, stakeLine.right() - font.width(limits), stakeLine.y(), UiPalette.MUTED);
                }
            }
            choices.forEach(this::choice);
            boolean freeOnly = choices.stream().allMatch(choice -> choice.stake().amount().orElse(1) == 0);
            if (freeOnly && !choices.isEmpty()) {
                Rect last = choices.getLast().area();
                text(fit(FREE_ONLY, area.right() - last.right() - 2 * PAD), last.right() + 2 * PAD, middle(last), UiPalette.MUTED);
            }
        }

        private void choice(Choice choice) {
            Stake stake = choice.stake();
            Rect box = choice.area();
            boolean hovered = hovered(stake.item());
            ShopArt.panel(g, box, stake.chosen() ? PICKED : hovered ? UiPalette.HOVER : UiPalette.RAISED,
                    stake.chosen() || hovered ? UiPalette.CYAN : 0);
            List<String> labels = labels(stake);
            String fitting = ShopArt.fitting(font, labels, box.width() - 2);
            // Never a part of an amount: the tooltip has the whole one.
            String label = fitting.isEmpty() ? ELLIPSIS : fitting;
            boolean money = stake.amount().orElse(stake.chosen() ? 1 : 0) > 0;
            text(label, box.x() + (box.width() - font.width(label)) / 2, middle(box),
                    stake.chosen() ? UiPalette.CYAN : money ? UiPalette.GOLD : UiPalette.TEXT);
        }

        private List<String> labels(Stake stake) {
            if (stake.amount().isEmpty()) {
                List<String> labels = new ArrayList<>();
                if (stake.chosen()) {
                    stake.item().lore().stream().filter(line -> line.startsWith("Chosen: ")).findFirst()
                            .ifPresent(line -> labels.add(line.substring("Chosen: ".length())));
                    labels.addAll(numbers(GameData.number(info.tag(), "stake")));
                }
                labels.addAll(List.of("Other amount", "Other"));
                return labels;
            }
            long units = stake.amount().getAsLong();
            if (units == 0) {
                return List.of("Free game", "Free");
            }
            List<String> labels = new ArrayList<>(List.of(stake.item().name()));
            labels.addAll(numbers(units));
            return labels;
        }

        /** Exact numbers without the currency, from long to short; empty when the server's decimals are invalid. */
        private List<String> numbers(long units) {
            String full = GameData.amount(units, GameData.decimals(info.tag()));
            if (full.isEmpty()) {
                return List.of();
            }
            if (full.endsWith(",000,000")) {
                return List.of(full, full.substring(0, full.length() - ",000,000".length()) + "m");
            }
            return full.endsWith(",000") ? List.of(full, full.substring(0, full.length() - ",000".length()) + "k") : List.of(full);
        }

        private void backButton() {
            Item item = button("back");
            if (item != null) {
                ShopArt.button(g, font, back, Icon.BACK, List.of("Back"), Look.QUIET, hovered(item));
            }
        }

        private void turn(String act, Rect box, Icon icon) {
            Item item = button(act);
            ShopArt.button(g, font, box, icon, List.of(""), item == null ? Look.OFF : Look.QUIET, item != null && hovered(item));
        }

        private boolean hovered(Item item) {
            return item.slot() == pointed;
        }

        private static int middle(Rect box) {
            return box.y() + (box.height() - GLYPH + 1) / 2;
        }

        private void lines(List<String> lines, int x, int y, int color) {
            for (int i = 0; i < lines.size(); i++) {
                text(lines.get(i), x, y + i * LINE, color);
            }
        }

        private void text(String value, int x, int y, int color) {
            if (!value.isEmpty()) {
                ShopArt.text(g, font, value, x, y, 1, color);
            }
        }

        private String fit(String value, int width) {
            if (font.width(value) <= width) {
                return value;
            }
            int head = width - font.width(ELLIPSIS);
            return head < 0 ? "" : font.plainSubstrByWidth(value, head).stripTrailing() + ELLIPSIS;
        }

        private List<String> wrap(String value, int width, int most) {
            if (most <= 0) {
                return List.of();
            }
            List<String> lines = font.getSplitter().splitLines(value, Math.max(1, width), Style.EMPTY).stream().map(FormattedText::getString).toList();
            if (lines.size() <= most) {
                return lines;
            }
            List<String> shown = new ArrayList<>(lines.subList(0, most - 1));
            shown.add(fit(String.join(" ", lines.subList(most - 1, lines.size())), width));
            return shown;
        }
    }

    /** The picture of a game in pixels, so it needs no texture. */
    private record GameArt(GuiGraphics g, Rect r) {
        private static final String[] PIG = {
            "..........PPPP..",
            "....SSSS..PPPPP.",
            ".PPPSSSSPPPPPWE.",
            "PPPPSSSSPPPPPPNN",
            "DPPPSSSSPPPPPPNN",
            ".PPPPSSPPPPPPPP.",
            ".PPPPPPPPPP.....",
            ".PP.PP..PP.PP...",
            ".DD.DD..DD.DD..."};
        private static final String[] FACE = {
            "HHHHHHHH", "HHHHHHHH", "HKKKKKKH", "KKKKKKKK", "KWBKKBWK", "KKKMMKKK", "KKHHHHKK", "KKHHHHKK"};
        private static final String[] CROSS = {"X.X", ".X.", "X.X"};
        private static final String[] PLUS = {".Y.", "YYY", ".Y."};
        private static final String[] BOARD = {"...R...", "..RG...", "..GGR..", ".RGRGR."};
        private static final int[] SADDLES = {0xFFC93A3A, 0xFF3FB8E8, 0xFF4CC47A, UiPalette.GOLD};
        private static final float[] PLACES = {0.36F, 0.60F, 0.16F, 0.46F};
        private static final int WALL = 0xFF1B1510;
        private static final int JOINT = 0xFF120E0A;
        private static final int SHELF = 0xFF5F3F20;
        private static final int SHELF_TOP = 0xFF80592F;
        private static final int DIRT = 0xFF6A4A27;
        private static final int DIRT_DARK = 0xFF5B3E20;
        private static final int GRASS = 0xFF33591F;
        private static final int BLUE = 0xFF2A55A8;
        private static final int BLUE_EDGE = 0xFF5C8ADB;
        private static final int HOLE = 0xFF0F1830;
        private static final int RIM = 0xFFF7CB5C;
        private static final int COIN = 0xFFE5A22E;
        private static final int COIN_DARK = 0xFFB87418;
        private static final int MARK = 0xFF7A4A12;
        private static final int RED_PIECE = 0xFFD9414E;
        private static final int RED_DARK = 0xFF8E1F2B;

        void draw(Game game) {
            if (r.width() < 16 || r.height() < 16) {
                return;
            }
            if (game == Game.RACE) {
                together(this::race);
                return;
            }
            together(this::wall);
            ShopArt.glow(g, r.x() + r.width() / 2, r.y() + r.height() / 2, Math.min(r.width(), r.height()) / 2, UiPalette.GOLD);
            together(game == Game.COINFLIP ? this::coins : this::board);
        }

        // On its own every fill is a draw call; this makes it one for the whole part.
        @SuppressWarnings("deprecation")
        private void together(Runnable fills) {
            g.drawManaged(fills);
        }

        private int shelf() {
            return Math.max(3, r.height() / 11);
        }

        private void wall() {
            box(r.x(), r.y(), r.width(), r.height(), WALL);
            int brick = Math.max(4, r.height() / 14);
            for (int y = r.y() + brick; y < r.bottom(); y += brick) {
                box(r.x(), y, r.width(), 1, JOINT);
            }
            box(r.x(), r.bottom() - shelf(), r.width(), shelf(), SHELF);
            box(r.x(), r.bottom() - shelf(), r.width(), 1, SHELF_TOP);
        }

        private void coins() {
            int shelf = shelf();
            int space = Math.min(r.width() / 5, (r.height() - shelf) * 2 / 5);
            int pixel = Math.max(1, space / 12);
            int radius = Math.max(4, space / pixel);
            int cy = r.bottom() - shelf - radius * pixel;
            int step = r.width() / 4;
            for (int side = -1; side <= 1; side += 2) {
                int cx = r.x() + r.width() / 2 + side * step;
                disc(cx, cy, radius, pixel, COIN_DARK);
                disc(cx, cy, radius - 1, pixel, RIM);
                disc(cx, cy, radius - 2, pixel, COIN);
                if (side < 0) {
                    int scale = Math.max(1, radius * pixel / 8);
                    sprite(FACE, cx - 4 * scale, cy - 4 * scale, scale, 0);
                } else {
                    int scale = Math.max(1, radius * pixel / 9);
                    Icon.STAR.runs().forEach(run -> box(cx - Icon.STAR.width() * scale / 2 + run.x() * scale,
                            cy - Icon.STAR.height() * scale / 2 + run.y() * scale, run.width() * scale, scale, MARK));
                }
            }
        }

        private void race() {
            int lanes = SADDLES.length;
            int finish = r.x() + r.width() * 7 / 8;
            for (int lane = 0; lane < lanes; lane++) {
                int top = r.y() + lane * r.height() / lanes;
                int height = r.y() + (lane + 1) * r.height() / lanes - top;
                box(r.x(), top, r.width(), height, DIRT);
                for (int i = 0; i < 6; i++) {
                    box(r.x() + (i * 37 + lane * 19 + 5) % (r.width() - 3), top + 2 + (i * 5 + lane) % Math.max(1, height - 3), 3, 1, DIRT_DARK);
                }
                box(r.x(), top, r.width(), 1 + height / 16, GRASS);
            }
            int square = Math.max(1, r.height() / 24);
            for (int y = 0; y * square < r.height(); y++) {
                int height = Math.min(square, r.height() - y * square);
                box(finish, r.y() + y * square, square, height, y % 2 == 0 ? 0xFFFFFFFF : 0xFF101010);
                box(finish + square, r.y() + y * square, square, height, y % 2 == 0 ? 0xFF101010 : 0xFFFFFFFF);
            }
            int lane = r.height() / lanes;
            int pixel = Math.max(1, Math.min((lane - 1) / PIG.length, r.width() / 4 / PIG[0].length()));
            for (int i = 0; i < lanes && lane > PIG.length - 2; i++) {
                int top = r.y() + (i + 1) * r.height() / lanes - PIG.length * pixel - Math.max(0, (lane - PIG.length * pixel) / 3);
                sprite(PIG, r.x() + Math.round(PLACES[i] * r.width()), Math.max(r.y(), top), pixel, SADDLES[i]);
            }
        }

        private void board() {
            int shelf = shelf();
            int columns = BOARD[0].length();
            int size = Math.min((r.width() - 8) / columns, (r.height() - shelf - 4) / BOARD.length);
            int left = r.x() + (r.width() - columns * size) / 2;
            int top = r.bottom() - shelf - BOARD.length * size - 1;
            box(left - 2, top - 2, columns * size + 4, BOARD.length * size + 3, BLUE);
            box(left - 2, top - 2, columns * size + 4, 1, BLUE_EDGE);
            box(left - 2, top - 2, 1, BOARD.length * size + 3, BLUE_EDGE);
            int pixel = Math.max(1, size / 12);
            int radius = Math.max(1, (size - Math.max(2, size / 6)) / 2 / pixel);
            for (int row = 0; row < BOARD.length; row++) {
                for (int column = 0; column < columns; column++) {
                    int cx = left + column * size + size / 2;
                    int cy = top + row * size + size / 2;
                    char piece = BOARD[row].charAt(column);
                    boolean red = piece == 'R';
                    disc(cx, cy, radius, pixel, piece == '.' ? HOLE : red ? RED_DARK : COIN_DARK);
                    if (piece != '.') {
                        disc(cx, cy, radius - 1, pixel, red ? RED_PIECE : RIM);
                        int mark = Math.max(1, radius * pixel / 4);
                        sprite(red ? CROSS : PLUS, cx - mark * 3 / 2, cy - mark * 3 / 2, mark, 0);
                    }
                }
            }
        }

        private void disc(int cx, int cy, int radius, int pixel, int color) {
            for (int row = -radius; row < radius; row++) {
                int half = (int) Math.round(Math.sqrt(radius * radius - (row + 0.5) * (row + 0.5)));
                box(cx - half * pixel, cy + row * pixel, 2 * half * pixel, pixel, color);
            }
        }

        private void sprite(String[] rows, int x, int y, int scale, int saddle) {
            for (int row = 0; row < rows.length; row++) {
                String line = rows[row];
                for (int start = 0; start < line.length(); ) {
                    char pixel = line.charAt(start);
                    int end = start;
                    while (end < line.length() && line.charAt(end) == pixel) {
                        end++;
                    }
                    box(x + start * scale, y + row * scale, (end - start) * scale, scale, color(pixel, saddle));
                    start = end;
                }
            }
        }

        private static int color(char pixel, int saddle) {
            return switch (pixel) {
                case 'P' -> 0xFFF0A0A0;
                case 'D' -> 0xFFC87878;
                case 'N' -> 0xFFD87F86;
                case 'S' -> saddle;
                case 'W' -> 0xFFFFFFFF;
                case 'E' -> 0xFF20140F;
                case 'H' -> 0xFF3B2414;
                case 'K' -> 0xFFB98567;
                case 'B' -> 0xFF4C4FA8;
                case 'M' -> 0xFF8A5A40;
                case 'X' -> RED_DARK;
                case 'Y' -> MARK;
                default -> 0;
            };
        }

        private void box(int x, int y, int width, int height, int color) {
            if (width > 0 && height > 0 && color != 0) {
                g.fill(x, y, x + width, y + height, color);
            }
        }
    }
}
