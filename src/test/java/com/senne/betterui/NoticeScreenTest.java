package com.senne.betterui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.SheetGlyphInfo;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.CommandDispatcher;
import com.senne.betterui.HubLayout.Rect;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.InputType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemCooldowns;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
    private static final List<String> SENT = new ArrayList<>();
    private static Minecraft minecraft;
    private static Language originalLanguage;
    private static boolean serverHasBetterUi;

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
        minecraft = Minecraft.getInstance();
        set(Minecraft.class, minecraft, "font", ViewCanvas.font(new GameGlyphs()));
        set(Minecraft.class, minecraft, "timer", new DeltaTracker.Timer(20, 0, millis -> millis));
        originalLanguage = Language.getInstance();
        Language.inject(new ModTexts(originalLanguage, texts()));
    }

    @BeforeEach
    void joinServer() throws Exception {
        LocalPlayer player = allocate(LocalPlayer.class);
        set(Player.class, player, "cooldowns", new ItemCooldowns());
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
        Language.inject(originalLanguage);
        NativeMenuScreenTest.stopClient();
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"480, 270, 2, true", "667, 393, 3, false", "960, 540, 3, false"})
    void everyRowAndTextFits(int width, int height, int columns, boolean scrolls) throws Exception {
        NoticeScreen screen = opened(width, height);
        NoticeScreen.Layout layout = layout(screen);
        Rect view = layout.list().viewport();
        for (Rect part : List.of(layout.band(), layout.quiet(), view, layout.list().track(), layout.done(), layout.footer())) {
            assertEquals(part, part.intersect(layout.frame()), "outside the panel");
        }
        assertEquals(PageFrame.of(ModalShell.of(width, height).content()).back(), layout.done());
        assertTrue(layout.band().bottom() < view.y() && view.bottom() < layout.done().y());
        assertEquals(columns, rows(screen).stream().map(AbstractWidget::getX).distinct().count());
        assertEquals(scrolls, rows(screen).stream().anyMatch(row -> row.getBottom() > view.bottom()));
        List<Rect> areas = rows(screen).stream().map(NoticeScreenTest::area).toList();
        for (int i = 0; i < areas.size(); i++) {
            for (Rect other : areas.subList(i + 1, areas.size())) {
                Rect overlap = areas.get(i).intersect(other);
                assertTrue(overlap.width() == 0 || overlap.height() == 0, areas.get(i) + " covers " + other);
            }
        }

        Set<String> seen = new HashSet<>();
        for (int key : List.of(InputConstants.KEY_HOME, InputConstants.KEY_PAGEDOWN, InputConstants.KEY_PAGEDOWN, InputConstants.KEY_PAGEDOWN)) {
            screen.keyPressed(key, 0, 0);
            Canvas canvas = draw(screen, 0, 0);
            canvas.texts.forEach(text -> seen.add(text.text()));
            assertEquals(List.of(view), canvas.clips);
        }
        assertTrue(seen.stream().noneMatch(text -> text.endsWith("...")), "cut off: " + seen);
        for (SwitchRow row : switches(screen)) {
            assertTrue(seen.contains(row.getMessage().getString()), row.getMessage().getString());
        }
        assertEquals(!scrolls, seen.contains("Answers to your actions"));
    }

    @ParameterizedTest(name = "{0}x{1}, {2} in the shop")
    @CsvSource({"667, 393, 5, SHOP", "667, 393, 6, EVENTS", "667, 393, 7, EVENTS", "960, 540, 5, SHOP", "960, 540, 6, EVENTS", "960, 540, 7, EVENTS"})
    void moreShopRowsStillFitWithoutScrolling(int width, int height, int shop, NoticeKind.Group aboveOther) {
        NoticeScreen.Layout layout = NoticeScreen.Layout.of(width, height);
        Rect view = layout.list().viewport();
        Map<NoticeKind.Group, List<NoticeKind>> groups = new EnumMap<>(NoticeKind.Group.class);
        Map.of(NoticeKind.EVENT_BAR, 5, NoticeKind.LEVEL_GAINS, 7, NoticeKind.SHOP_SALES, shop, NoticeKind.UI_UPDATES, 2)
                .forEach((kind, count) -> groups.put(kind.group(), Collections.nCopies(count, kind)));

        NoticeScreen.Content content = NoticeScreen.Content.of(layout.size(), view.width(), groups, 0);

        assertTrue(content.height() <= view.height(), content.height() + " in " + view.height());
        for (List<NoticeScreen.Section> column : content.columns()) {
            int end = 0;
            for (NoticeScreen.Section section : column) {
                assertTrue(section.box().y() >= end && section.row(section.kinds().size() - 1).bottom() <= section.box().bottom());
                end = section.box().bottom();
            }
            assertTrue(end <= content.height());
        }
        assertEquals(List.of(aboveOther, NoticeKind.Group.OTHER), content.columns().stream().filter(column -> column.size() > 1)
                .findFirst().orElseThrow().stream().map(NoticeScreen.Section::group).toList());
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"212, 100", "212, 44", "181, 26", "228, 36"})
    void theFireworksStayInTheirStripAndOffTheName(int width, int height) {
        Rect area = new Rect(20, 30, width, height);
        ViewCanvas canvas = new ViewCanvas();
        NoticeScreen.fireworks(canvas, area);
        canvas.assertInside(area);
        assertTrue(canvas.stacks.getFirst().stack().is(Items.FIREWORK_ROCKET));
        int name = area.x() + 11 + Math.round(ViewCanvas.FONT.width("Events") * 1.5F);
        List<Rect> sparks = canvas.quads().stream().map(ViewCanvas.Quad::area).filter(quad -> !quad.equals(area)).toList();
        assertFalse(sparks.isEmpty());
        assertTrue(sparks.stream().allMatch(spark -> spark.x() > name), "a spark behind the name");
    }

    @Test
    void onlyOfferedKindsGetAColumn() {
        NoticeScreen.Content content = NoticeScreen.Content.of(NoticeScreen.Size.FULL, 660,
                EnumSet.of(NoticeKind.LEVEL_GAINS, NoticeKind.UI_UPDATES), 0);

        assertEquals(List.of(List.of(NoticeKind.LEVEL_GAINS), List.of(NoticeKind.UI_UPDATES)),
                content.columns().stream().map(column -> column.stream().flatMap(section -> section.kinds().stream()).toList()).toList());
    }

    @Test
    void theRowUnderTheMouseIsExplainedBelowTheList() throws Exception {
        NoticeScreen screen = opened(960, 540);
        SwitchRow sales = row(screen, NoticeKind.SHOP_SALES);
        assertHides(screen, "shop.sales.description");

        List<String> texts = draw(screen, sales.getX() + 20, sales.getY() + 5).texts.stream().map(Drawn::text).toList();

        assertTrue(texts.contains(Component.translatable("notices.betterui.shop.sales.description").getString()));
    }

    @Test
    void everyTextOfThePageExists() throws Exception {
        JsonObject texts = texts();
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
    @CsvSource({"480, 270", "960, 540"})
    void theRowsReplaceTheLoadingTextWithoutMovingThePage(int width, int height) throws Exception {
        NoticeScreen screen = open(width, height);
        Rect panel = layout(screen).frame();
        assertEquals(List.of(), rows(screen));
        assertFalse(quiet(screen).active);
        assertShows(screen, "loading", UiPalette.TEXT);
        assertEquals(List.of("request"), SENT);

        answer(ALL_ON);

        assertEquals(NoticeKind.values().length, rows(screen).size());
        assertTrue(quiet(screen).active);
        assertEquals(panel, layout(screen).frame());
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
        assertNoRows("offline", UiPalette.TEXT);
        assertFalse(draw(open(960, 540), 0, 0).texts.stream().anyMatch(drawn -> drawn.text().equals("Wardrobe")), "a link without a server");
    }

    @Test
    void aServerWithoutTheModCannotTurnOffAnything() throws Exception {
        serverHasBetterUi = false;
        assertNoRows("unsupported", UiPalette.TEXT);
        assertEquals(List.of(), SENT);
    }

    @Test
    void anOlderServerCannotTurnOffAnything() throws Exception {
        NoticeScreen screen = open(960, 540);
        ClientUi.snapshot("{\"leveling\":{\"level\":12}}");
        assertShows(screen, "unsupported", UiPalette.TEXT);
        assertEquals(List.of(), rows(screen));

        assertNoRows("unsupported", UiPalette.TEXT);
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
        assertShows(screen, "loading", UiPalette.TEXT);
    }

    @Test
    void lateAnswersKeepTheClickAndTheFocus() throws Exception {
        NoticeScreen screen = opened(480, 270);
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

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"480, 270", "960, 540"})
    void theKeyboardReachesEveryRow(int width, int height) throws Exception {
        NoticeScreen screen = opened(width, height);
        minecraft.setLastInputType(InputType.KEYBOARD_TAB);
        for (GuiEventListener stop : screen.children()) {
            screen.keyPressed(InputConstants.KEY_TAB, 0, 0);
            assertFocused(screen, stop);
        }

        minecraft.setLastInputType(InputType.KEYBOARD_ARROW);
        screen.setFocused(quiet(screen));
        for (NoticeKind kind : List.of(NoticeKind.EVENT_POPUP, NoticeKind.EVENT_BAR)) {
            screen.keyPressed(InputConstants.KEY_DOWN, 0, 0);
            assertFocused(screen, row(screen, kind));
        }
        screen.keyPressed(InputConstants.KEY_RIGHT, 0, 0);
        assertEquals(NoticeKind.Group.LEVELS, NoticeKind.values()[rows(screen).indexOf(screen.getFocused())].group());
        screen.setFocused(row(screen, NoticeKind.UI_UPDATES));
        screen.keyPressed(InputConstants.KEY_DOWN, 0, 0);
        assertSame(screen.children().getLast(), screen.getFocused());
    }

    @Test
    void rowsReactToTheMouseOnlyWhereTheListShowsThem() throws Exception {
        NoticeScreen screen = opened(480, 270);
        Rect view = layout(screen).list().viewport();
        SwitchRow hidden = row(screen, NoticeKind.SHOP_SALES);
        assertTrue(hidden.getY() >= view.bottom());
        assertFalse(hidden.mouseClicked(hidden.getX() + 20, hidden.getY() + 5, 0));
        assertTrue(isOn(hidden));

        scroll(screen, -50);
        SwitchRow last = row(screen, NoticeKind.COINFLIP_INVITE);
        assertTrue(last.getBottom() <= view.bottom());
        click(screen, last);
        assertFalse(isOn(last));
        assertTrue(rows(screen).stream().filter(row -> row != last).allMatch(NoticeScreenTest::isOn));
    }

    @Test
    void theBarMovesTheListAndStopsAtBothEnds() throws Exception {
        NoticeScreen screen = opened(480, 270);
        HubLayout list = layout(screen).list();
        SwitchRow first = rows(screen).getFirst();
        int top = first.getY();
        int x = list.track().x() + 1;
        assertTrue(screen.mouseClicked(x, list.track().y() + 1, 0));
        assertEquals(top, first.getY(), "taking the bar does not move it");
        assertTrue(screen.mouseDragged(x, 5000, 0, 0, 0));
        int end = first.getY();
        assertTrue(end < top);
        assertTrue(screen.mouseReleased(x, 5000, 0));
        scroll(screen, -1);
        assertEquals(end, first.getY());
        scroll(screen, 50);
        assertEquals(top, first.getY());
    }

    @Test
    void theGearAndTheCrossLeadBack() throws Exception {
        BetterUiConfigScreen settings = new BetterUiConfigScreen(new PauseScreen(true));
        ModalShell shell = ModalShell.of(960, 540);
        for (Rect button : List.of(shell.settingsArea(SettingButton.font()::width), shell.closeArea(SettingButton.font()::width))) {
            NoticeScreen screen = new NoticeScreen(settings);
            minecraft.screen = screen;
            screen.init(minecraft, 960, 540);
            assertTrue(screen.mouseClicked(button.x() + 2, button.y() + 5, 0));
            assertSame(settings, minecraft.screen);
        }
    }

    @Test
    void theSettingsOpenThePageAndItReturnsToThem() throws Exception {
        BetterUiConfigScreen settings = new BetterUiConfigScreen(new PauseScreen(true));
        minecraft.screen = settings;
        settings.init(minecraft, 960, 540);
        assertTrue(settings.isPauseScreen());
        AbstractWidget link = settings.children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
                .filter(widget -> widget.getMessage().equals(Component.translatable("options.betterui.notices"))).findFirst().orElseThrow();

        assertTrue(settings.mouseClicked(link.getX() + 20, link.getY() + 5, 0));

        NoticeScreen screen = assertInstanceOf(NoticeScreen.class, minecraft.screen);
        assertFalse(screen.isPauseScreen(), "a paused world never answers");
        screen.init(minecraft, 960, 540);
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

    private static JsonObject texts() throws IOException {
        try (Reader reader = new InputStreamReader(NoticeScreenTest.class.getResourceAsStream("/assets/betterui/lang/en_us.json"))) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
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

    private static Rect area(SwitchRow row) {
        return new Rect(row.getX(), row.getY(), row.getWidth(), row.getHeight());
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
            assertEquals(area(row), area(row).intersect(layout(screen).list().viewport()), row.getMessage() + " is not in view");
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
        assertSame(screen.children().getLast(), screen.getFocused());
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

    /** The game does not load the texts of a mod in a test. */
    private static final class ModTexts extends Language {
        private final Language game;
        private final JsonObject texts;

        private ModTexts(Language game, JsonObject texts) {
            this.game = game;
            this.texts = texts;
        }

        @Override
        public String getOrDefault(String key, String defaultValue) {
            return texts.has(key) ? texts.get(key).getAsString() : game.getOrDefault(key, defaultValue);
        }

        @Override
        public boolean has(String key) {
            return texts.has(key) || game.has(key);
        }

        @Override
        public boolean isDefaultRightToLeft() {
            return false;
        }

        @Override
        public FormattedCharSequence getVisualOrder(FormattedText text) {
            return game.getVisualOrder(text);
        }
    }

    /** The widths of the font of the game. */
    private static final class GameGlyphs extends FontSet {
        private GameGlyphs() {
            super(null, Style.DEFAULT_FONT);
        }

        @Override
        public GlyphInfo getGlyphInfo(int character, boolean filterFishyGlyphs) {
            return new GameGlyph(switch (character) {
                case 'i', '.', ',', ':', ';', '!', '\'' -> 2;
                case 'l' -> 3;
                case 't', 'I', ' ', '"' -> 4;
                case 'f', 'k' -> 5;
                default -> 6;
            });
        }
    }

    private record GameGlyph(float advance) implements GlyphInfo {
        @Override
        public float getAdvance() {
            return advance;
        }

        @Override
        public BakedGlyph bake(Function<SheetGlyphInfo, BakedGlyph> stitcher) {
            throw new UnsupportedOperationException();
        }
    }

    private record Drawn(String text, int color) {
    }

    private static final class Canvas extends GuiGraphics {
        private final List<Drawn> texts = new ArrayList<>();
        private final List<Rect> clips = new ArrayList<>();
        private Rect clip;

        private Canvas() {
            super(minecraft, new ViewCanvas().bufferSource());
        }

        @Override
        public void flush() {
        }

        @Override
        public void fill(RenderType type, int left, int top, int right, int bottom, int z, int color) {
        }

        @Override
        public void renderItem(ItemStack stack, int x, int y) {
        }

        @Override
        public void renderItemDecorations(Font font, ItemStack stack, int x, int y, String count) {
        }

        @Override
        public void blit(ResourceLocation texture, int x, int y, int width, int height, float u, float v, int uWidth, int vHeight,
                int textureWidth, int textureHeight) {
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
        public CommandDispatcher<SharedSuggestionProvider> getCommands() {
            return new CommandDispatcher<>();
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
