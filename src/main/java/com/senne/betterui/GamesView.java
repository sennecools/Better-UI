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
    private static final Pattern STAKE = Pattern.compile("stake:(\\d{1,18})");

    private static final int CARD_FROM = 100;
    private static final int INVITES = 120;
    private static final int SEND = 280;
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
    private boolean priceShown = true;
    private boolean knownInvites;
    private boolean heardInvites;
    private String heardRace = "";
    private String announcement = "";

    private PageFrame frame = PageFrame.of(new Rect(0, 0, 0, 0));
    private Rect invites = frame.area();
    private Rect send = frame.area();
    private Rect line = frame.area();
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
        frame = PageFrame.of(area);
        cards = List.of();
        tiles = List.of();
        choices = List.of();
        List<Cell> cells = new ArrayList<>();
        if (info == null) {
            announcement = "";
        } else {
            lobby = GameData.string(info.tag(), "game").equals("lobby");
            if (lobby) {
                arrangeLobby(cells);
                hearLobby();
            } else {
                arrangePicker(cells);
                announcement = pickerNews();
            }
        }
        layout = new MenuLayout(cells, 0, 1, info != null && !lobby && paged() ? frame.pager() : null);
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
        boolean shown = layout.cells().stream().anyMatch(cell -> cell.slot() == slot)
                || layout.pager() != null && (slot == serverPage(false) || slot == serverPage(true));
        boolean person = tiles.stream().anyMatch(tile -> tile.person().item().slot() == slot && !tile.person().enabled());
        boolean active = items.stream().anyMatch(item -> item.slot() == slot && item.enabled() && (priceShown || !item.act().equals("send")));
        return shown && !shift && !person && active ? slot : NONE;
    }

    @Override
    public int serverPage(boolean next) {
        Item item = button(next ? "next" : "prev");
        return item == null ? NONE : item.slot();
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
        Rect title = frame.title();
        int gap = frame.size().gap;
        int invitesWidth = Math.min(title.width() * 2 / 3, INVITES);
        invites = new Rect(title.right() - invitesWidth, title.y(), invitesWidth, title.height());
        Rect room = room(frame.foot().y() - gap);
        Game[] games = Game.values();
        int cardWidth = (room.width() + gap) / games.length - gap;
        boolean beside = cardWidth >= CARD_FROM;
        int words = large() ? 70 : 50;
        int cardHeight = Math.min(room.height(), cardWidth * 3 / 5 + 2 + words);
        int cardTop = room.y() + (room.height() - cardHeight) / 2;
        List<Card> placed = new ArrayList<>();
        for (int i = 0; i < games.length; i++) {
            Item item = button(games[i].act, games[i].slot);
            Rect card = beside ? new Rect(edge(room.x(), room.width(), gap, games.length, i), cardTop, 0, cardHeight)
                    : new Rect(room.x(), edge(room.y(), room.height(), gap, games.length, i), room.width(), 0);
            card = beside ? new Rect(card.x(), card.y(), edge(room.x(), room.width(), gap, games.length, i + 1) - gap - card.x(), card.height())
                    : new Rect(card.x(), card.y(), card.width(), edge(room.y(), room.height(), gap, games.length, i + 1) - gap - card.y());
            Rect art = beside ? new Rect(card.x() + 1, card.y() + 1, card.width() - 2, card.height() - 2 - words)
                    : new Rect(card.x() + 1, card.y() + 1, Math.min(64, card.width() / 3), card.height() - 2);
            placed.add(new Card(games[i], item, card, art));
            if (item != null) {
                cells.add(cell(item, card));
            }
        }
        cards = List.copyOf(placed);
        addCell(cells, button("invites"), invites);
        addCell(cells, button("back"), frame.back());
    }

    private void arrangePicker(List<Cell> cells) {
        int gap = frame.size().gap;
        Rect area = frame.area();
        int right = paged() ? frame.pager().x() - gap : area.right();
        Rect main = frame.main(Math.min(SEND, right - frame.back().right() - gap));
        send = new Rect(right - main.width(), main.y(), main.width(), main.height());
        int choiceTop = send.y() - gap - Ui.Button.SMALL.height;
        line = new Rect(area.x(), choiceTop - Ui.SMALL - Ui.LINE, area.width(), Ui.LINE);
        List<Stake> stakes = stakes();
        List<Choice> placed = new ArrayList<>();
        int places = Math.max(ROWS, stakes.size());
        for (int i = 0; i < stakes.size(); i++) {
            int left = edge(area.x(), area.width(), gap, places, i);
            int width = edge(area.x(), area.width(), gap, places, i + 1) - gap - left;
            placed.add(new Choice(stakes.get(i), new Rect(left, choiceTop, width, Ui.Button.SMALL.height)));
        }
        choices = List.copyOf(placed);

        placePeople(people(), room(line.y() - gap), large() ? Ui.SMALL : Ui.TIGHT);
        cells.add(cell(info, line));
        tiles.forEach(tile -> cells.add(cell(tile.person().item(), tile.area())));
        choices.forEach(choice -> cells.add(cell(choice.stake().item(), choice.area())));
        addCell(cells, button("back"), frame.back());
        addCell(cells, button("send", SEND_SLOT), send);
    }

    private boolean large() {
        return frame.size() == PageFrame.Size.LARGE;
    }

    /** From below the title to this height. */
    private Rect room(int bottom) {
        Rect title = frame.title();
        int top = title.bottom() + frame.size().gap;
        return new Rect(title.x(), top, title.width(), bottom - top);
    }

    private void placePeople(List<Person> people, Rect room, int gap) {
        if (people.isEmpty()) {
            return;
        }
        grid = grid(people.size(), room, gap);
        List<Tile> placed = new ArrayList<>();
        for (int i = 0; i < people.size(); i++) {
            Rect tile = new Rect(room.x() + i % grid.columns() * (grid.width() + gap), room.y() + i / grid.columns() * (grid.height() + gap),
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
            int face = upright ? Math.min(MAX_FACE, Math.min(height - UPRIGHT_TEXT, width - 2 * Ui.SMALL))
                    : Math.min(MAX_ROW_FACE, Math.min(height, width / 3));
            face = Math.max(LEAST_TILE, face / 8 * 8);
            int nameRoom = upright ? width - 2 * Ui.SMALL : width - face - 3 * Ui.SMALL;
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
        long page = GameData.number(info.tag(), "page");
        long pages = GameData.number(info.tag(), "pages");
        return info.name() + (paged() && page >= 0 && page < pages ? ". Page " + (page + 1) + " of " + pages : "");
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
            Rect title = frame.title();
            Rect foot = frame.foot();
            Ui.text(g, font, LOBBY, title, Ui.Type.TITLE, Ui.Align.LEFT, UiPalette.TEXT);
            Item toggle = button("invites");
            if (toggle != null) {
                toggle(hovered(toggle));
            }
            cards.forEach(this::card);
            backButton();
            int left = frame.back().right() + Ui.NORMAL;
            Ui.text(g, font, "Invites come in chat. Click one to join.", new Rect(left, foot.y(), foot.right() - left, foot.height()),
                    Ui.Type.BODY, Ui.Align.RIGHT, UiPalette.MUTED);
        }

        void picker() {
            Ui.text(g, font, PICKER, frame.title(), Ui.Type.TITLE, Ui.Align.LEFT, UiPalette.TEXT);
            if (tiles.isEmpty()) {
                Ui.text(g, font, "Nobody else is online", room(line.y()), Ui.Type.HEADING, Ui.Align.CENTER, UiPalette.MUTED);
            }
            tiles.forEach(this::person);
            help();
            choices.forEach(this::choice);
            backButton();
            Item item = button("send", SEND_SLOT);
            if (item != null) {
                String name = item.name();
                int price = name.lastIndexOf(" for ");
                List<String> labels = !item.enabled() ? List.of(name, "Pick first") : price < 0 ? List.of(name)
                        : List.of(name, "Ask" + name.substring(price), name.substring(price + " for ".length()));
                priceShown = !Ui.fitting(font, labels, send.width() - 2 * Ui.SMALL).isEmpty();
                boolean active = item.enabled() && priceShown;
                Ui.button(g, font, send, null, labels, active ? Look.PRIMARY : Look.OFF, active && hovered(item));
            }
        }

        // A refusal needs the whole line above the stakes.
        private void help() {
            String refusal = refusal();
            String label = refusal.isEmpty() ? "Stake per player" : refusal;
            Ui.text(g, font, label, line, Ui.Type.BODY, Ui.Align.LEFT, refusal.isEmpty() ? UiPalette.TEXT : UiPalette.RED);
            Item other = button("other");
            String limits = info.lore().contains(FREE_ONLY) ? FREE_ONLY : other == null ? "" : String.join("  ", other.lore().stream()
                    .filter(text -> text.startsWith("Min: ") || text.startsWith("Max: ")).toList());
            int left = Math.min(line.right(), line.x() + font.width(label) + Ui.NORMAL);
            Rect rest = new Rect(left, line.y(), line.right() - left, line.height());
            Ui.text(g, font, Ui.fitting(font, List.of(limits), rest.width()), rest, Ui.Type.BODY, Ui.Align.RIGHT, UiPalette.MUTED);
        }

        private void toggle(boolean hovered) {
            Rect track = new Rect(invites.right() - Ui.SWITCH_WIDTH, invites.y() + (invites.height() - Ui.SWITCH_HEIGHT) / 2,
                    Ui.SWITCH_WIDTH, Ui.SWITCH_HEIGHT);
            Ui.toggle(g, track, GameData.flag(info.tag(), "invites"), true, hovered);
            ShopArt.icon(g, Icon.MAIL, invites.x(), invites.y() + (invites.height() - Icon.MAIL.height()) / 2, 1, UiPalette.CYAN);
            int left = invites.x() + Icon.MAIL.width() + Ui.SMALL;
            Ui.text(g, font, "Chat invites", new Rect(left, invites.y(), track.x() - Ui.SMALL - left, invites.height()),
                    Ui.Type.BODY, Ui.Align.LEFT, UiPalette.TEXT);
        }

        private void card(Card card) {
            Rect box = card.area();
            Rect art = card.art();
            boolean on = card.enabled();
            boolean hovered = on && hovered(card.item());
            Ui.card(g, box, Ui.State.PLAIN, hovered);
            new GameArt(g, art).draw(card.game());
            if (!on) {
                g.fill(art.x(), art.y(), art.right(), art.bottom(), MenuPainter.alpha(UiPalette.BACKDROP, 0xB0));
            }
            boolean under = art.bottom() < box.bottom() - 1;
            int pad = frame.size().gap;
            int left = under ? box.x() + pad : art.right() + pad;
            int room = box.right() - pad - left;
            Ui.Type type = large() ? Ui.Type.TITLE : Ui.Type.HEADING;
            Rect title = new Rect(left, under ? art.bottom() + Ui.SMALL : box.y() + 1, room, type.height());
            Ui.text(g, font, card.game().title, title, type, Ui.Align.LEFT, on ? UiPalette.TEXT : UiPalette.DISABLED);
            int y = title.bottom() + pad / 2;
            int bottom = under ? box.bottom() - pad : box.bottom() - 1;
            if (!on) {
                lines(Ui.wrap(font, reason(card), room, Math.max(1, (bottom - y + 2) / Ui.LINE)), left, y, room, UiPalette.RED);
                return;
            }
            // Keeps the state clear of the arrow.
            int narrow = room - ARROW;
            int stateTop = under ? bottom - Ui.Type.BODY.height() : y + Ui.LINE;
            List<String> about = under ? Ui.wrap(font, card.game().about.getFirst(), room, Math.max(0, (stateTop - y) / Ui.LINE))
                    : List.of(Ui.fitting(font, card.game().about, narrow));
            lines(about, left, y, room, UiPalette.MUTED);
            lines(state(card, narrow), left, stateTop, narrow, UiPalette.GOLD);
            int arrow = large() ? 2 : 1;
            ShopArt.icon(g, Icon.RIGHT, box.right() - pad - Icon.RIGHT.width() * arrow, bottom - Icon.RIGHT.height() * arrow, arrow, UiPalette.CYAN);
        }

        private List<String> state(Card card, int room) {
            List<String> states = card.game() == Game.RACE ? raceStates(card.item())
                    : card.game() == Game.FOUR && GameData.flag(info.tag(), "playing") ? List.of("Back to your game", "Your game")
                    : card.item().lore();
            String shown = Ui.fitting(font, states, room);
            return shown.isEmpty() ? states.stream().limit(1).toList() : List.of(shown);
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
            Ui.card(g, box, person.picked() ? Ui.State.CHOSEN : Ui.State.PLAIN, hovered);
            int fill = person.picked() ? UiPalette.CHOSEN_FILL : UiPalette.RAISED;
            int face = grid.face();
            int color = person.picked() ? UiPalette.CYAN : on ? UiPalette.TEXT : UiPalette.DISABLED;
            String state = person.picked() ? "Picked" : on ? "" : String.join(" ", person.item().lore());
            int stateColor = person.picked() ? UiPalette.CYAN : UiPalette.MUTED;
            if (grid.upright()) {
                int room = box.width() - 2 * Ui.SMALL;
                face(person, box.x() + (box.width() - face) / 2, box.y() + (box.height() - UPRIGHT_TEXT - face) / 2 + 2, face, on, fill);
                line(person.name(), box.x() + Ui.SMALL, box.bottom() - 2 * Ui.LINE - 4, room, Ui.Align.CENTER, color);
                line(state, box.x() + Ui.SMALL, box.bottom() - Ui.LINE - 3, room, Ui.Align.CENTER, stateColor);
                return;
            }
            face(person, box.x() + Ui.SMALL, box.y() + (box.height() - face) / 2, face, on, fill);
            int left = box.x() + face + 2 * Ui.SMALL;
            int room = box.right() - Ui.SMALL - left;
            boolean two = !state.isEmpty() && box.height() >= 2 * Ui.LINE;
            int top = box.y() + (box.height() - (two ? Ui.LINE : 0) - Ui.Type.BODY.height()) / 2;
            line(person.name(), left, top, room, Ui.Align.LEFT, color);
            if (two) {
                line(state, left, top + Ui.LINE, room, Ui.Align.LEFT, stateColor);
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

        private void choice(Choice choice) {
            Stake stake = choice.stake();
            boolean other = stake.amount().isEmpty();
            long units = stake.amount().orElse(stake.chosen() ? GameData.number(info.tag(), "stake") : 0);
            // An amount that does not fit leaves only its coin: the tooltip has it.
            List<String> labels = units > 0 ? List.of(GameData.amount(units, GameData.decimals(info.tag())))
                    : other ? List.of("Other amount", "Other") : List.of("Free game", "Free");
            Ui.button(g, font, choice.area(), other ? Icon.PEN : units > 0 ? Icon.COIN : null, labels,
                    stake.chosen() ? Look.OUTLINED : Look.QUIET, hovered(stake.item()));
        }

        private void backButton() {
            Item item = button("back");
            if (item != null) {
                Ui.back(g, font, frame.back(), hovered(item));
            }
        }

        private boolean hovered(Item item) {
            return item.slot() == pointed;
        }

        private void lines(List<String> lines, int x, int y, int room, int color) {
            for (int i = 0; i < lines.size(); i++) {
                line(lines.get(i), x, y + i * Ui.LINE, room, Ui.Align.LEFT, color);
            }
        }

        private void line(String value, int x, int y, int room, Ui.Align align, int color) {
            Ui.text(g, font, value, new Rect(x, y, room, Ui.Type.BODY.height()), Ui.Type.BODY, align, color);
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
            if (game == Game.COINFLIP) {
                coins();
            } else {
                together(this::board);
            }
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
            // The coin grows in steps of 12, so this keeps it on the shelf.
            int size = space < 12 ? 2 * space : space / 6 * 12;
            for (int side = 1; side <= 3; side += 2) {
                FlipArt.coin(g, new Rect(r.x() + side * r.width() / 4 - size / 2, r.bottom() - shelf - size, size, size), side == 1);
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
