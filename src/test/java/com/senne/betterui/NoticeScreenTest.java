package com.senne.betterui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import com.senne.betterui.HubLayout.Rect;
import java.io.InputStreamReader;
import java.io.Reader;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.InputType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import sun.misc.Unsafe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NoticeScreenTest {
    private static final Screen PARENT = null;
    private static final NoticeState ALL_ON = everyKind(true);
    // The height of the list with every kind and a note of two lines.
    private static final int FULL_HEIGHT = 556;
    private static final List<String> SENT = new ArrayList<>();
    private static Minecraft minecraft;
    private static boolean serverHasBetterUi;

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
        minecraft = Minecraft.getInstance();
    }

    @BeforeEach
    void joinServer() throws Exception {
        LocalPlayer player = allocate(LocalPlayer.class);
        set(LocalPlayer.class, player, "connection", allocate(RecordingConnection.class));
        minecraft.player = player;
        // A page without a world draws the panorama, which needs a real window.
        minecraft.level = allocate(ClientLevel.class);
        minecraft.setLastInputType(InputType.MOUSE);
        serverHasBetterUi = true;
        SENT.clear();
    }

    @AfterEach
    void leaveServer() {
        ClientUi.onLoggingOut(null);
        minecraft.player = null;
        minecraft.level = null;
        minecraft.screen = null;
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"320, 240, 304, 124", "427, 240, 340, 124", "640, 360, 340, 244", "960, 540, 340, 424", "1920, 1080, 340, 556"})
    void everyPartFitsAndTheListTakesTheRest(int width, int height, int panelWidth, int listHeight) {
        NoticeScreen.Layout layout = NoticeScreen.Layout.of(width, height, FULL_HEIGHT);
        Rect panel = layout.panel();
        Rect view = layout.list().viewport();
        Rect track = layout.list().track();

        assertEquals(panelWidth, panel.width());
        assertEquals(listHeight, view.height());
        assertEquals(panel, panel.intersect(new Rect(8, 8, width - 16, height - 16)));
        for (Rect part : List.of(layout.quiet(), view, track, layout.done())) {
            assertEquals(part, part.intersect(panel), "outside the panel");
        }
        assertTrue(panel.y() + BetterUiConfigScreen.Layout.HEADER_HEIGHT < layout.quiet().y());
        assertTrue(layout.quiet().bottom() < view.y());
        assertTrue(view.bottom() < layout.done().y());
        assertTrue(layout.done().bottom() < panel.bottom());
        assertTrue(view.right() < track.x(), "the scrollbar covers the switches");
        assertEquals(listHeight < FULL_HEIGHT, layout.list().maxScroll(FULL_HEIGHT) > 0);
    }

    @Test
    void aShortPageHasASmallPanelThatDoesNotScroll() {
        NoticeScreen.Layout layout = NoticeScreen.Layout.of(960, 540, 50);

        assertEquals(50, layout.list().viewport().height());
        assertEquals(new Rect(310, 195, 340, 150), layout.panel());
        assertEquals(0, layout.list().maxScroll(50));
    }

    @Test
    void headingsAndRowsFollowEachOtherWithoutOverlap() {
        NoticeScreen.Content content = NoticeScreen.Content.of(EnumSet.allOf(NoticeKind.class), 20);

        assertEquals(FULL_HEIGHT, content.height());
        assertEquals(List.of(NoticeKind.values()), List.copyOf(content.rows().keySet()));
        assertEquals(List.of(NoticeKind.Group.values()), List.copyOf(content.headings().keySet()));
        int end = 0;
        for (NoticeKind kind : NoticeKind.values()) {
            assertTrue(content.top(kind) >= end, kind + " overlaps the row above it");
            assertTrue(content.rows().get(kind) >= content.top(kind));
            end = content.rows().get(kind) + SettingButton.DESCRIBED_HEIGHT;
        }
        assertTrue(content.noteY() > end);
    }

    @Test
    void onlyOfferedKindsTakeRoomAndTheEdgesIncludeTheirText() {
        NoticeScreen.Content content = NoticeScreen.Content.of(EnumSet.of(NoticeKind.EVENT_BAR, NoticeKind.UI_UPDATES), 10);

        assertEquals(new NoticeScreen.Content(Map.of(NoticeKind.Group.EVENTS, 0, NoticeKind.Group.OTHER, 44),
                Map.of(NoticeKind.EVENT_BAR, 14, NoticeKind.UI_UPDATES, 58), 88, 98), content);
        assertEquals(0, content.top(NoticeKind.EVENT_BAR));
        assertEquals(38, content.bottom(NoticeKind.EVENT_BAR));
        assertEquals(44, content.top(NoticeKind.UI_UPDATES));
        assertEquals(98, content.bottom(NoticeKind.UI_UPDATES));
    }

    @Test
    void everyTextOfThePageExists() throws Exception {
        JsonObject texts;
        try (Reader reader = new InputStreamReader(NoticeScreenTest.class.getResourceAsStream("/assets/betterui/lang/en_us.json"))) {
            texts = JsonParser.parseReader(reader).getAsJsonObject();
        }
        List<String> keys = new ArrayList<>(List.of("options.betterui.notices", "options.betterui.notices.description"));
        for (String key : List.of("title", "quiet", "quiet.description", "always", "offline", "unsupported", "loading", "no_answer")) {
            keys.add("notices.betterui." + key);
        }
        for (NoticeKind.Group group : NoticeKind.Group.values()) {
            keys.add("notices.betterui.group." + group.name().toLowerCase(Locale.ROOT));
        }
        for (NoticeKind kind : NoticeKind.values()) {
            keys.add("notices.betterui." + kind.id());
            keys.add("notices.betterui." + kind.id() + ".description");
        }

        assertEquals(List.of(), keys.stream().filter(key -> !texts.has(key)).toList());
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"320, 240", "960, 540"})
    void theRowsReplaceTheLoadingTextWithoutMovingThePage(int width, int height) throws Exception {
        NoticeScreen screen = open(width, height);
        Rect panel = layout(screen).panel();
        assertEquals(List.of(), rows(screen));
        assertFalse(quiet(screen).active);
        assertShows(screen, "loading", UiPalette.MUTED);
        assertEquals(List.of("request"), SENT);

        answer(ALL_ON);

        assertEquals(NoticeKind.values().length, rows(screen).size());
        assertTrue(quiet(screen).active);
        assertEquals(panel, layout(screen).panel());
    }

    @Test
    void aKnownStateShowsAtOnce() throws Exception {
        answer(ALL_ON.with(NoticeKind.SHOP_SALES, false));

        NoticeScreen screen = open(960, 540);

        for (NoticeKind kind : NoticeKind.values()) {
            assertEquals(kind != NoticeKind.SHOP_SALES, isOn(row(screen, kind)), kind.id());
        }
        assertEquals(List.of("request"), SENT, "it still asks for the latest state");
    }

    @Test
    void outsideAServerThePageSaysSo() throws Exception {
        minecraft.player = null;
        assertNoRows("offline", UiPalette.MUTED);
    }

    @Test
    void aServerWithoutTheModCannotTurnOffAnything() throws Exception {
        serverHasBetterUi = false;
        assertNoRows("unsupported", UiPalette.MUTED);
        assertEquals(List.of(), SENT);
    }

    @Test
    void anOlderServerCannotTurnOffAnything() throws Exception {
        NoticeScreen screen = open(960, 540);
        ClientUi.snapshot("{\"leveling\":{\"level\":12}}");
        assertShows(screen, "unsupported", UiPalette.MUTED);
        assertEquals(List.of(), rows(screen));

        assertNoRows("unsupported", UiPalette.MUTED);
    }

    @Test
    void aSilentServerIsNamedUntilItAnswers() throws Exception {
        NoticeScreen screen = open(960, 540);
        tick(screen, NoticeSync.ANSWER_TICKS);
        assertShows(screen, "no_answer", UiPalette.RED);

        answer(ALL_ON);
        assertEquals(NoticeKind.values().length, rows(screen).size());
        assertHides(screen, "no_answer");
        SENT.clear();

        click(screen, row(screen, NoticeKind.EVENT_POPUP));
        assertFalse(isOn(row(screen, NoticeKind.EVENT_POPUP)));
        tick(screen, NoticeSync.PACE_TICKS + NoticeSync.MAX_ATTEMPTS * NoticeSync.ANSWER_TICKS);
        assertTrue(isOn(row(screen, NoticeKind.EVENT_POPUP)), "the page must not show a choice that the server never got");
        assertShows(screen, "no_answer", UiPalette.RED);
        assertEquals("request", SENT.getLast());
    }

    @Test
    void anUnreadableSnapshotIsNoAnswer() throws Exception {
        NoticeScreen screen = open(960, 540);
        ClientUi.snapshot("{");
        assertShows(screen, "loading", UiPalette.MUTED);
    }

    @Test
    void lateAnswersKeepTheClickAndTheFocus() throws Exception {
        NoticeScreen screen = opened(320, 240);
        SwitchRow row = row(screen, NoticeKind.EVENT_BAR);
        minecraft.setLastInputType(InputType.KEYBOARD_TAB);
        screen.setFocused(row);

        assertTrue(screen.keyPressed(InputConstants.KEY_RETURN, 0, 0));
        assertFalse(isOn(row));
        answer(ALL_ON);
        assertFalse(isOn(row), "an older answer flipped the switch back");
        tick(screen, NoticeSync.PACE_TICKS);
        answer(ALL_ON);
        assertFalse(isOn(row), "an older answer flipped the switch back");
        answer(ALL_ON.with(NoticeKind.EVENT_BAR, false));
        assertFalse(isOn(row));

        assertEquals(List.of("notice event.bar off"), SENT);
        assertSame(row, row(screen, NoticeKind.EVENT_BAR));
        assertSame(row, screen.getFocused());
    }

    @Test
    void theTopSwitchTurnsEverythingOffAndARowStaysAnException() throws Exception {
        NoticeScreen screen = opened(960, 540);
        click(screen, quiet(screen));
        assertTrue(isOn(quiet(screen)));
        tick(screen, NoticeSync.PACE_TICKS);
        answer(everyKind(false).withQuiet(true));
        assertTrue(rows(screen).stream().noneMatch(NoticeScreenTest::isOn));

        click(screen, row(screen, NoticeKind.SHOP_SALES));
        assertTrue(isOn(row(screen, NoticeKind.SHOP_SALES)));
        assertTrue(isOn(quiet(screen)));
        tick(screen, NoticeSync.PACE_TICKS);
        assertEquals(List.of("notices_quiet on", "notice shop.sales on"), SENT);
    }

    @Test
    void closingSendsTheClicksThatStillWaitOneByOne() throws Exception {
        NoticeScreen screen = opened(960, 540);
        click(screen, row(screen, NoticeKind.EVENT_POPUP));
        click(screen, row(screen, NoticeKind.EVENT_BAR));
        for (int i = 0; i < NoticeSync.PACE_TICKS; i++) {
            ClientUi.sendNotices(null);
        }
        assertEquals(List.of(), SENT, "the open page does this itself");

        screen.removed();
        minecraft.screen = null;
        assertEquals(List.of(), SENT);
        for (int i = 0; i < NoticeSync.PACE_TICKS; i++) {
            ClientUi.sendNotices(null);
        }
        assertEquals(List.of("notice event.popup off"), SENT);

        answer(ALL_ON.with(NoticeKind.EVENT_POPUP, false));
        assertFalse(isOn(row(open(960, 540), NoticeKind.EVENT_BAR)), "opening again lost a click");
        minecraft.screen = null;
        for (int i = 0; i < NoticeSync.PACE_TICKS; i++) {
            ClientUi.sendNotices(null);
        }
        assertEquals(List.of("notice event.popup off", "notice event.bar off"), SENT);
    }

    @ParameterizedTest(name = "{0}x{1}, key {2} and back with {3}")
    @CsvSource({"320, 240, 264, 265, KEYBOARD_ARROW", "960, 540, 264, 265, KEYBOARD_ARROW", "1920, 1080, 264, 265, KEYBOARD_ARROW",
        "320, 240, 258, 0, KEYBOARD_TAB", "960, 540, 258, 0, KEYBOARD_TAB"})
    void theKeyboardVisitsEveryRowInViewAndThenTheButton(int width, int height, int next, int previous, InputType input)
            throws Exception {
        NoticeScreen screen = opened(width, height);
        minecraft.setLastInputType(input);
        List<? extends GuiEventListener> stops = screen.children();
        assertEquals(NoticeKind.values().length + 2, stops.size());

        for (GuiEventListener stop : stops) {
            screen.keyPressed(next, 0, 0);
            assertFocused(screen, stop);
        }
        if (previous != 0) {
            for (GuiEventListener stop : stops.reversed().subList(1, stops.size())) {
                screen.keyPressed(previous, 0, 0);
                assertFocused(screen, stop);
            }
        }
    }

    // The last row of a group can end exactly where the list ends, with the button nearer than the next row.
    @Test
    void theArrowsReachTheNextGroupFromTheEdgeOfTheList() throws Exception {
        NoticeScreen screen = opened(320, 240);
        minecraft.setLastInputType(InputType.KEYBOARD_ARROW);
        SwitchRow last = row(screen, NoticeKind.EVENT_FIREWORKS);
        screen.setFocused(last);
        assertEquals(layout(screen).list().viewport().bottom(), last.getBottom());

        screen.keyPressed(InputConstants.KEY_DOWN, 0, 0);
        assertFocused(screen, row(screen, NoticeKind.LEVEL_POPUP));

        scroll(screen, 100);
        screen.keyPressed(InputConstants.KEY_UP, 0, 0);
        assertFocused(screen, last);
    }

    @Test
    void theFocusShowsTheTextAroundTheFirstAndTheLastRow() throws Exception {
        NoticeScreen screen = opened(320, 240);
        Rect view = layout(screen).list().viewport();
        minecraft.setLastInputType(InputType.KEYBOARD_TAB);

        screen.setFocused(row(screen, NoticeKind.UI_UPDATES));
        assertTrue(view.bottom() - row(screen, NoticeKind.UI_UPDATES).getBottom() > NoticeScreen.Content.GAP, "the note is cut off");

        screen.setFocused(row(screen, NoticeKind.LEVEL_POPUP));
        assertEquals(view.y() + NoticeScreen.Content.HEADING_HEIGHT, row(screen, NoticeKind.LEVEL_POPUP).getY());
    }

    @Test
    void aMouseClickDoesNotScroll() throws Exception {
        NoticeScreen screen = opened(320, 240);
        Rect view = layout(screen).list().viewport();
        SwitchRow cut = row(screen, NoticeKind.EVENT_FIREWORKS);
        assertTrue(cut.getY() < view.bottom() && cut.getBottom() > view.bottom(), "the test needs a row that is cut off");
        int y = cut.getY();

        assertTrue(screen.mouseClicked(view.x() + 20, y + 1, 0));

        assertFalse(isOn(cut));
        assertEquals(y, cut.getY());
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"320, 240", "960, 540"})
    void rowsReactToTheMouseOnlyWhereTheListShowsThem(int width, int height) throws Exception {
        NoticeScreen screen = opened(width, height);
        Rect view = layout(screen).list().viewport();
        Set<Boolean> seen = new HashSet<>();
        for (int position = 0; position <= 1; position++) {
            screen.keyPressed(position == 0 ? InputConstants.KEY_HOME : InputConstants.KEY_END, 0, 0);
            for (SwitchRow row : rows(screen)) {
                for (int y = row.getY(); y < row.getBottom(); y++) {
                    boolean shown = y >= view.y() && y < view.bottom();
                    seen.add(shown);
                    assertEquals(shown, row.isMouseOver(view.x() + 20, y));
                }
                boolean on = isOn(row);
                boolean shown = view.contains(view.x() + 20, row.getY());
                assertEquals(shown, row.mouseClicked(view.x() + 20, row.getY(), 0));
                assertEquals(shown ? !on : on, isOn(row));
            }
        }
        assertEquals(Set.of(true, false), seen);
    }

    @Test
    void hiddenRowsDoNotLightUpUnderTheTopSwitchOrTheButton() throws Exception {
        NoticeScreen screen = opened(320, 240);
        NoticeScreen.Layout layout = layout(screen);
        Rect view = layout.list().viewport();

        screen.keyPressed(InputConstants.KEY_END, 0, 0);
        Canvas canvas = draw(screen, layout.quiet().x() + 20, layout.quiet().y() + 10);
        assertEquals(List.of(view), canvas.clips);
        assertTrue(quiet(screen).isHovered());
        assertTrue(rows(screen).stream().noneMatch(AbstractWidget::isHovered));

        screen.keyPressed(InputConstants.KEY_HOME, 0, 0);
        draw(screen, layout.done().x() + 20, layout.done().y() + 5);
        assertTrue(rows(screen).stream().noneMatch(AbstractWidget::isHovered));

        draw(screen, view.x() + 20, row(screen, NoticeKind.EVENT_BAR).getY() + 5);
        assertEquals(List.of(row(screen, NoticeKind.EVENT_BAR)), rows(screen).stream().filter(AbstractWidget::isHovered).toList());
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"320, 240", "960, 540"})
    void theWheelTheKeysAndTheBarStopAtBothEnds(int width, int height) throws Exception {
        NoticeScreen screen = opened(width, height);
        HubLayout list = layout(screen).list();
        SwitchRow first = rows(screen).getFirst();
        SwitchRow last = rows(screen).getLast();
        int top = first.getY();
        scroll(screen, 1);
        assertEquals(top, first.getY());
        scroll(screen, -1);
        assertEquals(top - 24, first.getY());

        screen.keyPressed(InputConstants.KEY_END, 0, 0);
        int end = last.getY();
        assertTrue(last.getBottom() < list.viewport().bottom());
        scroll(screen, -50);
        assertEquals(end, last.getY());

        for (int page = 0; page < NoticeKind.values().length; page++) {
            screen.keyPressed(InputConstants.KEY_PAGEUP, 0, 0);
        }
        assertEquals(top, first.getY());

        int x = list.track().x() + 1;
        assertTrue(screen.mouseClicked(x, list.track().y() + 1, 0));
        assertEquals(top, first.getY(), "taking the bar does not move it");
        assertTrue(screen.mouseDragged(x, 5000, 0, 0, 0));
        assertEquals(end, last.getY());
        assertTrue(screen.mouseReleased(x, 5000, 0));
        screen.mouseDragged(x, 0, 0, 0, 0);
        assertEquals(end, last.getY());
    }

    @Test
    void resizingKeepsTheListInsideItsNewSize() throws Exception {
        NoticeScreen screen = opened(320, 240);
        screen.keyPressed(InputConstants.KEY_END, 0, 0);

        screen.resize(minecraft, 960, 540);

        Rect view = layout(screen).list().viewport();
        assertEquals(424, view.height());
        assertTrue(rows(screen).getLast().getBottom() < view.bottom());
        assertTrue(rows(screen).getLast().getBottom() > view.bottom() - 50, "there is an empty space below the list");
    }

    @Test
    void theSettingsOpenThePageAndItReturnsToThem() throws Exception {
        BetterUiConfigScreen settings = new BetterUiConfigScreen(new PauseScreen(true));
        minecraft.screen = settings;
        settings.init(minecraft, 320, 240);
        assertTrue(settings.isPauseScreen());
        Rect link = BetterUiConfigScreen.Layout.of(320, 240).notices();

        assertTrue(settings.mouseClicked(link.x() + 20, link.y() + 5, 0));

        NoticeScreen screen = assertInstanceOf(NoticeScreen.class, minecraft.screen);
        assertFalse(screen.isPauseScreen(), "a paused world never answers");
        screen.init(minecraft, 320, 240);
        Rect done = layout(screen).done();
        assertTrue(screen.mouseClicked(done.x() + 20, done.y() + 5, 0));
        assertSame(settings, minecraft.screen);
    }

    @Test
    void theCursorStaysWhenTheServerSwapsThePage() throws Exception {
        MouseHandler mouse = new MouseHandler(minecraft);
        set(Minecraft.class, minecraft, "mouseHandler", mouse);
        for (List<Screen> swap : List.of(
                List.<Screen>of(new NoticeScreen(PARENT), new BetterUiScreen(Tab.EVENTS)),
                List.<Screen>of(new BetterUiScreen(Tab.EVENTS), new NoticeScreen(PARENT)))) {
            point(mouse, false, 300, 200);
            ClientUi.onScreenClosing(new ScreenEvent.Closing(swap.getFirst()));
            point(mouse, true, 960, 540);
            ClientUi.onScreenOpening(new ScreenEvent.Opening(null, swap.getLast()));
            point(mouse, false, 960, 540);
            ClientUi.onScreenInit(new ScreenEvent.Init.Post(swap.getLast(), List.of(), listener -> { }, listener -> { }));
            assertEquals(300, mouse.xpos());
            assertEquals(200, mouse.ypos());
        }
    }

    @Test
    void buttonsOfOtherModsAreRemoved() throws Exception {
        NoticeScreen screen = opened(960, 540);
        List<GuiEventListener> listeners = new ArrayList<>(screen.children());
        listeners.add(Button.builder(Component.empty(), pressed -> { }).build());

        ClientUi.removeForeignButtons(new ScreenEvent.Init.Post(screen, listeners, listeners::add, listeners::remove));

        assertEquals(screen.children(), listeners);
    }

    private static NoticeScreen open(int width, int height) {
        NoticeScreen screen = new NoticeScreen(PARENT);
        minecraft.screen = screen;
        screen.init(minecraft, width, height);
        return screen;
    }

    // With every row on and the first request answered.
    private static NoticeScreen opened(int width, int height) {
        NoticeScreen screen = open(width, height);
        answer(ALL_ON);
        SENT.clear();
        return screen;
    }

    private static void answer(NoticeState state) {
        JsonObject kinds = new JsonObject();
        state.kinds().forEach((kind, on) -> kinds.addProperty(kind.id(), on));
        JsonObject notices = new JsonObject();
        notices.addProperty("quiet", state.quiet());
        notices.add("kinds", kinds);
        JsonObject snapshot = new JsonObject();
        snapshot.add("notices", notices);
        ClientUi.snapshot(snapshot.toString());
    }

    private static NoticeState everyKind(boolean on) {
        Map<NoticeKind, Boolean> kinds = new EnumMap<>(NoticeKind.class);
        for (NoticeKind kind : NoticeKind.values()) {
            kinds.put(kind, on);
        }
        return new NoticeState(false, kinds);
    }

    private static List<SwitchRow> switches(NoticeScreen screen) {
        return screen.children().stream().filter(SwitchRow.class::isInstance).map(SwitchRow.class::cast).toList();
    }

    private static SwitchRow quiet(NoticeScreen screen) {
        return switches(screen).getFirst();
    }

    private static List<SwitchRow> rows(NoticeScreen screen) {
        List<SwitchRow> switches = switches(screen);
        return switches.subList(1, switches.size());
    }

    // The page has every kind here, in the order of the enum.
    private static SwitchRow row(NoticeScreen screen, NoticeKind kind) {
        return rows(screen).get(kind.ordinal());
    }

    private static boolean isOn(SwitchRow row) {
        return row.narratedState().equals(CommonComponents.optionStatus(row.getMessage(), true));
    }

    private static NoticeScreen.Layout layout(NoticeScreen screen) throws ReflectiveOperationException {
        return (NoticeScreen.Layout) field(NoticeScreen.class, "layout").get(screen);
    }

    private static void click(NoticeScreen screen, SwitchRow row) {
        assertTrue(screen.mouseClicked(row.getX() + 20, row.getY() + 5, 0));
    }

    private static void scroll(NoticeScreen screen, double notches) throws ReflectiveOperationException {
        Rect view = layout(screen).list().viewport();
        assertTrue(screen.mouseScrolled(view.x() + 20, view.y() + 5, 0, notches));
    }

    private static void tick(NoticeScreen screen, int count) {
        for (int i = 0; i < count; i++) {
            screen.tick();
        }
    }

    private static void assertFocused(NoticeScreen screen, GuiEventListener expected) throws ReflectiveOperationException {
        assertSame(expected, screen.getFocused());
        if (rows(screen).contains(expected)) {
            SwitchRow row = (SwitchRow) expected;
            Rect area = new Rect(row.getX(), row.getY(), row.getWidth(), row.getHeight());
            assertEquals(area, area.intersect(layout(screen).list().viewport()), row.getMessage() + " is not in view");
        }
    }

    private static void assertNoRows(String message, int color) throws ReflectiveOperationException {
        NoticeScreen screen = open(960, 540);
        assertEquals(List.of(), rows(screen));
        assertFalse(quiet(screen).active);
        assertShows(screen, message, color);
        tick(screen, 2 * NoticeSync.ANSWER_TICKS - 1);
        minecraft.setLastInputType(InputType.KEYBOARD_TAB);
        screen.keyPressed(InputConstants.KEY_TAB, 0, 0);
        assertInstanceOf(FlatButton.class, screen.getFocused());
    }

    private static void assertShows(NoticeScreen screen, String key, int color) {
        String text = Component.translatable("notices.betterui." + key).getString();
        assertTrue(draw(screen, 0, 0).texts.contains(new Drawn(text, color)), text);
    }

    private static void assertHides(NoticeScreen screen, String key) {
        String text = Component.translatable("notices.betterui." + key).getString();
        assertTrue(draw(screen, 0, 0).texts.stream().noneMatch(drawn -> drawn.text().equals(text)), text);
    }

    private static Canvas draw(NoticeScreen screen, int mouseX, int mouseY) {
        Canvas canvas = new Canvas();
        screen.render(canvas, mouseX, mouseY, 0);
        return canvas;
    }

    private static void point(MouseHandler mouse, boolean grabbed, double x, double y) throws ReflectiveOperationException {
        set(MouseHandler.class, mouse, "mouseGrabbed", grabbed);
        set(MouseHandler.class, mouse, "xpos", x);
        set(MouseHandler.class, mouse, "ypos", y);
    }

    private static <T> T allocate(Class<T> type) throws ReflectiveOperationException {
        return type.cast(((Unsafe) field(Unsafe.class, "theUnsafe").get(null)).allocateInstance(type));
    }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void set(Class<?> owner, Object target, String name, Object value) throws ReflectiveOperationException {
        field(owner, name).set(target, value);
    }

    private record Drawn(String text, int color) {
    }

    private static final class Canvas extends GuiGraphics {
        private final List<Drawn> texts = new ArrayList<>();
        private final List<Rect> clips = new ArrayList<>();
        private Rect clip;

        private Canvas() {
            super(minecraft, null);
        }

        @Override
        public void fill(int minX, int minY, int maxX, int maxY, int color) {
        }

        @Override
        public int drawString(Font font, String text, int x, int y, int color, boolean shadow) {
            texts.add(new Drawn(text, color));
            return 0;
        }

        @Override
        public int drawString(Font font, FormattedCharSequence text, int x, int y, int color, boolean shadow) {
            StringBuilder plain = new StringBuilder();
            text.accept((index, style, codePoint) -> {
                plain.appendCodePoint(codePoint);
                return true;
            });
            return drawString(font, plain.toString(), x, y, color, shadow);
        }

        @Override
        public void enableScissor(int minX, int minY, int maxX, int maxY) {
            clip = new Rect(minX, minY, maxX - minX, maxY - minY);
            clips.add(clip);
        }

        @Override
        public void disableScissor() {
            clip = null;
        }

        @Override
        public boolean containsPointInScissor(int x, int y) {
            return clip == null || clip.contains(x, y);
        }
    }

    private static final class RecordingConnection extends ClientPacketListener {
        private RecordingConnection() {
            super(null, null, null);
        }

        @Override
        public boolean hasChannel(ResourceLocation payloadId) {
            return serverHasBetterUi;
        }

        @Override
        public void send(Packet<?> packet) {
            SENT.add(switch (((ServerboundCustomPayloadPacket) packet).payload()) {
                case Network.RequestSnapshotPayload request -> "request";
                case Network.UiActionPayload action -> action.action() + ' ' + action.arg();
                default -> throw new AssertionError(packet);
            });
        }
    }
}
