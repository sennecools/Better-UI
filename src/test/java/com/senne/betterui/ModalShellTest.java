package com.senne.betterui;

import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.SheetGlyphInfo;
import com.mojang.blaze3d.platform.Window;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.senne.betterui.HubLayout.Rect;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.joml.Matrix4f;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import sun.misc.Unsafe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class ModalShellTest {
    private static final int CONTAINER_ID = 7;
    private static final int DEFAULT_ADVANCE = 6;
    private static final int MODERN_ADVANCE = 5;
    private static final String VALUES = "{\"economy\":{\"balance\":\"$1,234.00\"},\"leveling\":{\"level\":12}}";
    private static final Runnable UNEXPECTED = () -> fail("The wrong button ran");
    private static final List<Object> SENT = new ArrayList<>();
    private static final List<Screen> SHOWN = new ArrayList<>();
    private static final List<String> COMMANDS = List.of("shops", "economy", "today", "limits");
    private static ShellMinecraft minecraft;
    private static boolean serverHasBetterUi;
    private static List<String> serverCommands;

    @TempDir
    Path directory;

    private ChatConfig.Values originalConfig;
    private MouseHandler mouse;
    private Window window;
    private final MenuCursor cursor = new MenuCursor();

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
        Minecraft base = Minecraft.getInstance();
        minecraft = allocate(ShellMinecraft.class);
        for (String shared : List.of("soundManager", "narrator")) {
            set(Minecraft.class, minecraft, shared, field(Minecraft.class, shared).get(base));
        }
        Map<ResourceLocation, FontSet> glyphs = new HashMap<>();
        set(Minecraft.class, minecraft, "font", new Font(id -> glyphs.computeIfAbsent(id, Glyphs::new), false));
        field(Minecraft.class, "instance").set(null, minecraft);
    }

    @BeforeEach
    void resetClient() throws Exception {
        originalConfig = ChatConfig.current();
        SENT.clear();
        SHOWN.clear();
        serverHasBetterUi = true;
        serverCommands = COMMANDS;
        window = allocate(Window.class);
        set(Window.class, window, "window", 1L);
        resize(1920, 1080);
        mouse = new MouseHandler(minecraft);
        set(Minecraft.class, minecraft, "window", window);
        set(Minecraft.class, minecraft, "mouseHandler", mouse);
        minecraft.player = null;
        minecraft.screen = null;
        ClientUi.forgetCursor();
        ClientUi.snapshot("{}");
    }

    @AfterEach
    void restoreConfig() {
        ChatConfig.set(directory.resolve("betterui-client.json"), originalConfig);
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({
        "1280, 720, 300, 160, 680, 400",
        "854, 480, 87, 40, 680, 400",
        "768, 432, 44, 16, 680, 400",
        "696, 416, 8, 8, 680, 400",
        "695, 416, 48, 36, 599, 344",
        "696, 415, 48, 36, 600, 343",
        "1920, 415, 620, 36, 680, 343",
        "640, 480, 48, 40, 544, 400",
        "640, 360, 48, 36, 544, 288",
        "480, 270, 48, 24, 384, 222",
        "320, 240, 28, 20, 264, 200",
        "214, 120, 4, 4, 206, 112"
    })
    void usesTheAgreedSizeAndMargins(int width, int height, int x, int y, int modalWidth, int modalHeight) {
        assertEquals(new ModalShell(x, y, modalWidth, modalHeight), ModalShell.of(width, height));
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"480, 270, 48, 24", "640, 360, 48, 36", "960, 540, 140, 70", "1920, 1080, 620, 340"})
    void drawnPanelFloatsInsideEqualMarginsInEveryStyle(int width, int height, int marginX, int marginY) {
        ClientUi.snapshot(VALUES);
        ModalShell shell = ModalShell.of(width, height);
        Rect panel = new Rect(marginX, marginY, width - 2 * marginX, height - 2 * marginY);
        List<Fill> outline = List.of(
                new Fill(new Rect(panel.x(), panel.y(), panel.width(), 1), UiPalette.BORDER),
                new Fill(new Rect(panel.x(), panel.bottom() - 1, panel.width(), 1), UiPalette.BORDER),
                new Fill(new Rect(panel.x(), panel.y() + 1, 1, panel.height() - 2), UiPalette.BORDER),
                new Fill(new Rect(panel.right() - 1, panel.y() + 1, 1, panel.height() - 2), UiPalette.BORDER));

        for (UiStyle style : UiStyle.values()) {
            use(style);
            Canvas canvas = draw(shell, "Home", shell.x() + shell.width() - 4, shell.y() + 13);

            assertEquals(List.of(panel), canvas.gradients);
            assertEquals(ModalShell.DIM, canvas.fills.getFirst().color());
            List<Fill> painted = canvas.fills.subList(1, canvas.fills.size());
            assertTrue(painted.containsAll(outline), () -> "the outline is incomplete in " + style);
            for (Fill fill : painted) {
                assertEquals(fill.area(), fill.area().intersect(panel), () -> fill + " leaves the panel in " + style);
            }
            for (Drawn text : canvas.texts) {
                assertTrue(text.x() > panel.x() && text.x() + text.width() < panel.right(), () -> text + " is clipped in " + style);
            }
        }
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"480, 270", "640, 360", "960, 540", "1920, 1080"})
    void navigationAndContentNeverOverlapInAnyStyle(int width, int height) {
        ModalShell shell = ModalShell.of(width, height);
        Rect panel = new Rect(shell.x(), shell.y(), shell.width(), shell.height());

        for (UiStyle style : UiStyle.values()) {
            ModalShell.Nav nav = shell.nav(label -> label.length() * advance(style));
            List<Rect> areas = new ArrayList<>(nav.tabs());
            areas.addAll(List.of(nav.coins(), nav.level(), nav.settings(), nav.close(), shell.content()));
            for (int i = 0; i < areas.size(); i++) {
                Rect area = areas.get(i);
                assertTrue(area.width() > 0 && area.height() > 0, () -> area + " is empty in " + style);
                assertEquals(area, area.intersect(panel), () -> area + " leaves the panel in " + style);
                for (Rect other : areas.subList(i + 1, areas.size())) {
                    Rect overlap = area.intersect(other);
                    assertTrue(overlap.width() == 0 || overlap.height() == 0, () -> area + " overlaps " + other + " in " + style);
                }
            }
        }
    }

    @Test
    void staysCenteredOnScreenAndWithinItsMaximumSize() {
        for (int width = 214; width <= 1920; width += 7) {
            for (int height = 120; height <= 1080; height += 7) {
                ModalShell shell = ModalShell.of(width, height);
                String screen = width + "x" + height + " " + shell;
                int right = width - shell.x() - shell.width();
                int bottom = height - shell.y() - shell.height();
                assertTrue(shell.x() >= 0 && shell.y() >= 0 && right >= 0 && bottom >= 0, screen);
                assertTrue(Math.abs(shell.x() - right) <= 1 && Math.abs(shell.y() - bottom) <= 1, screen);
                assertTrue(shell.width() > 0 && shell.width() <= 680 && shell.height() > ModalShell.NAV_HEIGHT && shell.height() <= 400, screen);
                if (width >= 696 && height >= 416) {
                    assertTrue(shell.width() == 680 && shell.height() == 400, screen);
                } else if (width >= 320 && height >= 240) {
                    assertTrue(shell.x() >= 28 && shell.y() >= 20, screen);
                }
            }
        }
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"320, 240", "640, 360", "1920, 1080"})
    void closeButtonClosesOnce(int width, int height) {
        ModalShell shell = ModalShell.of(width, height);
        AtomicInteger closes = new AtomicInteger();

        assertTrue(shell.click(shell.x() + shell.width() - 4, shell.y() + 13, closes::incrementAndGet, UNEXPECTED));
        clickCenter(shell, shell.closeArea(UiFonts.select(minecraft.font)::width), closes::incrementAndGet, UNEXPECTED);
        assertEquals(2, closes.get());
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"320, 240", "640, 360", "1920, 1080"})
    void settingsButtonRunsOnlyItsCallback(int width, int height) {
        ModalShell shell = ModalShell.of(width, height);
        AtomicInteger opens = new AtomicInteger();

        clickCenter(shell, shell.settingsArea(UiFonts.select(minecraft.font)::width), UNEXPECTED, opens::incrementAndGet);
        assertEquals(1, opens.get());
    }

    @Test
    void contentLeavesTheAgreedMargins() {
        assertEquals(new Rect(310, 200, 660, 350), ModalShell.of(1280, 720).content());
        for (int[] screen : new int[][] {{214, 120}, {320, 240}, {480, 270}, {640, 360}}) {
            ModalShell shell = ModalShell.of(screen[0], screen[1]);
            assertEquals(new Rect(shell.x() + 10, shell.y() + 40, shell.width() - 20, shell.height() - 50), shell.content());
        }
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"320, 240", "640, 360", "1920, 1080"})
    void unavailableViewsKeepTheMenuOpen(int width, int height) {
        ClientUi.snapshot(VALUES);
        ModalShell shell = ModalShell.of(width, height);
        ModalShell.Nav nav = shell.nav(UiFonts.select(minecraft.font)::width);

        for (Rect area : nav.tabs()) {
            clickCenter(shell, area, UNEXPECTED, UNEXPECTED);
        }
        clickCenter(shell, nav.coins(), UNEXPECTED, UNEXPECTED);
        clickCenter(shell, nav.level(), UNEXPECTED, UNEXPECTED);
        assertEquals(List.of(), SENT);
        assertEquals(List.of(), SHOWN);
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"320, 240", "640, 360", "1920, 1080"})
    void clicksOutsideTheNavigationAreLeftToTheMenu(int width, int height) {
        ModalShell shell = ModalShell.of(width, height);
        int right = shell.x() + shell.width();

        for (int x = 0; x < width; x += 3) {
            assertFalse(shell.click(x, shell.y() - 1, UNEXPECTED, UNEXPECTED));
            assertFalse(shell.click(x, shell.y() + ModalShell.NAV_HEIGHT, UNEXPECTED, UNEXPECTED));
        }
        assertFalse(shell.click(shell.x() - 1, shell.y() + 13, UNEXPECTED, UNEXPECTED));
        assertFalse(shell.click(right, shell.y() + 13, UNEXPECTED, UNEXPECTED));
    }

    @Test
    void neverShrinksWhileTheScreenGrows() {
        ModalShell previous = ModalShell.of(200, 100);
        for (int step = 1; step <= 800; step++) {
            ModalShell shell = ModalShell.of(200 + step, 100 + step);
            assertTrue(shell.width() >= previous.width() && shell.height() >= previous.height(), "step " + step);
            previous = shell;
        }
    }

    @Test
    void navigationFitsTheBarInOneRowWithoutOverlap() {
        for (int width = 214; width <= 1280; width++) {
            ModalShell shell = ModalShell.of(width, 240);
            ModalShell.Nav nav = shell.nav(label -> label.length() * 6);
            assertEquals(ModalShell.labels().size(), nav.tabs().size());
            assertTrue(nav.separatorX() >= nav.tabs().get(5).right() && nav.separatorX() < nav.tabs().get(6).x(),
                    "separator is not between Events and Limits at " + width);
            assertEquals(nav.coins() == null, nav.level() == null);

            List<Rect> row = new ArrayList<>(nav.tabs());
            if (nav.coins() != null) {
                row.addAll(List.of(nav.coins(), nav.level()));
            }
            row.addAll(List.of(nav.settings(), nav.close()));
            int right = shell.x() + 1;
            for (Rect area : row) {
                assertTrue(area.width() > 0 && area.x() >= right, area + " overlaps at " + width);
                assertTrue(area.y() > shell.y() && area.bottom() < shell.y() + ModalShell.NAV_HEIGHT, area + " leaves the bar at " + width);
                right = area.right();
            }
            assertEquals(shell.x() + shell.width() - 1, right);
        }
    }

    @Test
    void offersEveryViewInOrder() {
        assertEquals(List.of("Home", "Today", "Wardrobe", "Shop", "RTP", "Events", "Limits", "LagWatch"), ModalShell.labels());
    }

    @Test
    void keyboardAreasMatchTheDrawnNavigation() {
        ModalShell shell = ModalShell.of(960, 540);
        ModalShell.Nav nav = shell.nav(label -> label.length() * 6);
        assertEquals(nav.tabs().get(0), shell.hubArea(Tab.OVERVIEW, label -> label.length() * 6));
        assertEquals(nav.tabs().get(1), shell.hubArea(Tab.TODAY, label -> label.length() * 6));
        assertEquals(nav.tabs().get(5), shell.hubArea(Tab.EVENTS, label -> label.length() * 6));
        assertEquals(nav.tabs().get(6), shell.hubArea(Tab.LIMITS, label -> label.length() * 6));
        assertEquals(nav.tabs().get(7), shell.hubArea(Tab.LAGWATCH, label -> label.length() * 6));
        assertEquals(nav.settings(), shell.settingsArea(label -> label.length() * 6));
        assertEquals(nav.close(), shell.closeArea(label -> label.length() * 6));
    }

    @ParameterizedTest
    @EnumSource(UiStyle.class)
    void everyTextIsMeasuredAndDrawnInTheFontOfTheStyle(UiStyle style) {
        use(style);
        ClientUi.snapshot(VALUES);
        ModalShell shell = ModalShell.of(960, 540);
        Canvas canvas = draw(shell, "Home", 0, 0);

        int advance = advance(style);
        ModalShell.Nav nav = shell.nav(label -> label.length() * advance);
        List<String> expected = new ArrayList<>(ModalShell.labels());
        expected.addAll(List.of("$1,234.00", "Lv. 12"));
        assertEquals(expected, canvas.texts.stream().map(Drawn::text).toList());
        List<Rect> areas = new ArrayList<>(nav.tabs());
        int beforeCoins = ShopArt.Icon.COIN.width() + 3;
        areas.addAll(List.of(new Rect(nav.coins().x() + beforeCoins, nav.coins().y(), nav.coins().width() - beforeCoins, nav.coins().height()), nav.level()));
        for (int i = 0; i < areas.size(); i++) {
            Drawn drawn = canvas.texts.get(i);
            assertSame(UiFonts.select(minecraft.font), drawn.font());
            assertEquals(drawn.text().length() * advance, drawn.font().width(drawn.text()));
            assertEquals(areas.get(i).x() + (areas.get(i).width() - drawn.width()) / 2, drawn.x(), 0.51F, drawn.text());
        }
    }

    @ParameterizedTest(name = "{0} selects {1}")
    @CsvSource({"Overview, Home", "Home, Home", "Today, Today", "Shop, Shop", "Events, Events",
            "Limits, Limits", "Limits & RTP, Limits", "LagWatch, LagWatch"})
    void onlyTheActiveViewIsSelected(String active, String selected) {
        Canvas canvas = draw(ModalShell.of(960, 540), active, 0, 0);
        assertEquals(List.of(selected), canvas.texts.stream().filter(text -> text.color() == UiPalette.CYAN).map(Drawn::text).toList());
    }

    @ParameterizedTest
    @EnumSource(UiStyle.class)
    void tabsAreHitWhereTheStyleDrawsThem(UiStyle style) throws Exception {
        use(style);
        openMenu();
        ModalShell shell = ModalShell.of(960, 540);
        Rect shop = shell.nav(label -> label.length() * advance(style)).tabs().get(ModalShell.labels().indexOf("Shop"));

        assertTrue(shell.click(shop.x(), shop.y(), UNEXPECTED, UNEXPECTED));
        assertTrue(shell.click(shop.right() - 1, shop.bottom() - 1, UNEXPECTED, UNEXPECTED));
        assertEquals(List.of(CONTAINER_ID, "economy", "economy"), SENT);
    }

    @ParameterizedTest(name = "{0} opens {1}")
    @CsvSource({"Home, OVERVIEW", "Today, TODAY", "Events, EVENTS", "Limits, LIMITS", "LagWatch, LAGWATCH"})
    void pageTabsOpenTheirPageFromAMenuAndSelectItInTheHub(String label, Tab page) throws Exception {
        openMenu();
        clickTab(label);
        assertEquals(List.of("snapshot", CONTAINER_ID), SENT);
        assertEquals(1, SHOWN.size());
        assertEquals(page, shownTab(SHOWN.getFirst()));

        BetterUiScreen hub = new BetterUiScreen(Tab.PROGRESS);
        minecraft.screen = hub;
        clickTab(label);
        assertEquals(page, shownTab(hub));
        assertEquals(List.of("snapshot", CONTAINER_ID), SENT);
        assertEquals(1, SHOWN.size());
    }

    @ParameterizedTest(name = "{0} runs /{1}")
    @CsvSource({"Today, today", "Limits, limits"})
    void pageTabsOpenTheirMenuOnServersWithoutBetterUi(String label, String command) throws Exception {
        serverHasBetterUi = false;
        openMenu();
        clickTab(label);
        assertEquals(List.of(CONTAINER_ID, command), SENT);
        assertEquals(List.of(), SHOWN);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Home", "Today", "Events", "Limits", "LagWatch"})
    void pageTabsWithoutPageOrMenuAreDisabled(String label) throws Exception {
        serverHasBetterUi = false;
        // Commands of the same name must not enable the tabs that have no menu.
        serverCommands = List.of("shops", "economy", "betterui", "event", "lagwatch");
        openMenu();
        clickTab(label);
        assertEquals(List.of(), SENT);
        assertEquals(List.of(), SHOWN);
    }

    @Test
    void levelPillIsDisabledOnServersWithoutBetterUi() throws Exception {
        serverHasBetterUi = false;
        ClientUi.snapshot(VALUES);
        openMenu();
        ModalShell shell = ModalShell.of(960, 540);
        clickCenter(shell, shell.nav(UiFonts.select(minecraft.font)::width).level(), UNEXPECTED, UNEXPECTED);
        assertEquals(List.of(), SENT);
        assertEquals(List.of(), SHOWN);
    }

    @Test
    void coinsPillOpensTheEconomyHub() throws Exception {
        ClientUi.snapshot(VALUES);
        openMenu();
        ModalShell shell = ModalShell.of(960, 540);
        clickCenter(shell, shell.nav(UiFonts.select(minecraft.font)::width).coins(), UNEXPECTED, UNEXPECTED);
        assertEquals(List.of(CONTAINER_ID, "economy"), SENT);
    }

    @Test
    void levelPillOpensProgressFromAMenuAndSelectsItInTheHub() throws Exception {
        ClientUi.snapshot(VALUES);
        openMenu();
        ModalShell shell = ModalShell.of(960, 540);
        Rect level = shell.nav(UiFonts.select(minecraft.font)::width).level();
        clickCenter(shell, level, UNEXPECTED, UNEXPECTED);
        assertEquals(List.of("snapshot", CONTAINER_ID), SENT);
        assertEquals(1, SHOWN.size());
        assertEquals(Tab.PROGRESS, shownTab(SHOWN.getFirst()));

        BetterUiScreen hub = new BetterUiScreen(Tab.OVERVIEW);
        minecraft.screen = hub;
        clickCenter(shell, level, UNEXPECTED, UNEXPECTED);
        assertEquals(Tab.PROGRESS, shownTab(hub));
        assertEquals(1, SHOWN.size());
    }

    @Test
    void missingValuesLeaveAnEmptyUnclickablePill() throws Exception {
        openMenu();
        ModalShell shell = ModalShell.of(960, 540);
        ModalShell.Nav nav = shell.nav(UiFonts.select(minecraft.font)::width);
        for (Rect pill : List.of(nav.coins(), nav.level())) {
            assertFalse(shell.click(pill.x() + pill.width() / 2.0, pill.y() + pill.height() / 2.0, UNEXPECTED, UNEXPECTED));
        }
        assertEquals(ModalShell.labels().size(), draw(shell, "Home", 0, 0).texts.size());
    }

    @Test
    void longValuesShrinkInsideTheReservedPill() {
        ClientUi.snapshot("{\"economy\":{\"balance\":\"$123,456,789,012.00\"},\"leveling\":{\"level\":1234567}}");
        for (int[] screen : new int[][] {{320, 240}, {480, 270}, {1280, 720}}) {
            ModalShell shell = ModalShell.of(screen[0], screen[1]);
            ModalShell.Nav nav = shell.nav(UiFonts.select(minecraft.font)::width);
            List<Drawn> texts = draw(shell, "Home", 0, 0).texts;
            List<Rect> pills = List.of(nav.coins(), nav.level());
            for (int i = 0; i < pills.size(); i++) {
                Drawn drawn = texts.get(ModalShell.labels().size() + i);
                assertTrue(drawn.x() >= pills.get(i).x() && drawn.x() + drawn.width() <= pills.get(i).right(),
                        drawn + " leaves " + pills.get(i));
            }
        }
    }

    @ParameterizedTest(name = "{0} TPS")
    @CsvSource({"20, false", "17.9, false", "15, false", "14.9, true", "0, true", ", false"})
    void lagWatchShowsARedDotOnlyWhenTheServerIsUnhealthy(Double tps, boolean warning) {
        ClientUi.snapshot(tps == null ? "{\"lagwatch\":{}}" : "{\"lagwatch\":{\"tps\":" + tps + "}}");
        ModalShell shell = ModalShell.of(960, 540);
        Rect lagWatch = shell.hubArea(Tab.LAGWATCH, UiFonts.select(minecraft.font)::width);
        Canvas canvas = draw(shell, "Home", 0, 0);

        List<Integer> expected = warning ? List.of(UiPalette.RED, UiPalette.RED) : List.of();
        assertEquals(expected, canvas.fills.stream().filter(fill -> fill.area().equals(fill.area().intersect(lagWatch))).map(Fill::color).toList());

        Drawn label = canvas.texts.get(ModalShell.labels().indexOf("LagWatch"));
        float room = lagWatch.width() - (warning ? 8 : 0);
        assertEquals(lagWatch.x() + (room - label.width()) / 2, label.x(), 0.51F);
    }

    @Test
    void paletteHasTheAgreedColors() {
        assertEquals(List.of(0xFF0B0E16, 0xFF141926, 0xFF10141F, 0xFF1D2436, 0xFFF2B84B, 0xFF4CC9F0, 0xFF5BD48A, 0xFFFF5C5C),
                List.of(UiPalette.BACKDROP, UiPalette.PANEL_TOP, UiPalette.PANEL_BOTTOM, UiPalette.RAISED, UiPalette.GOLD,
                        UiPalette.CYAN, UiPalette.GREEN, UiPalette.RED));
        for (int color : List.of(UiPalette.BORDER, UiPalette.HOVER, UiPalette.TEXT, UiPalette.MUTED, UiPalette.DISABLED)) {
            assertEquals(0xFF, color >>> 24);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void tileIsOneFlatSurface(boolean highlighted) {
        Canvas canvas = new Canvas();
        Rect tile = new Rect(10, 20, 40, 16);
        UiPalette.tile(canvas, tile.x(), tile.y(), tile.width(), tile.height(), highlighted);

        assertEquals(List.of(new Fill(tile, highlighted ? UiPalette.HOVER : UiPalette.RAISED)), canvas.fills);
    }

    @Test
    void onlyTheCoinsAreGoldInTheHeader() {
        ClientUi.snapshot(VALUES);
        List<Drawn> texts = draw(ModalShell.of(960, 540), "Home", 0, 0).texts;
        assertEquals(List.of("$1,234.00"), texts.stream().filter(text -> text.color() == UiPalette.GOLD).map(Drawn::text).toList());
        assertEquals(List.of("Lv. 12"), texts.stream().filter(text -> text.color() == UiPalette.TEXT).map(Drawn::text).toList());
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {"52,150 coins; 52,150", "1 coin; 1", "$5.00; $5.00", "40 gems; 40 gems"})
    void theCoinReplacesTheWord(String balance, String shown) {
        ClientUi.snapshot("{\"economy\":{\"balance\":\"" + balance + "\"}}");
        assertEquals(shown, draw(ModalShell.of(960, 540), "Home", 0, 0).texts.getLast().text());
    }

    @Test
    void theCoinsAreAsWideAsTheirAmountAndNoTabMoves() {
        ModalShell shell = ModalShell.of(960, 540);
        ModalShell.Nav empty = shell.nav(label -> label.length() * 6);
        int before = 0;
        for (String balance : List.of("5 coins", "150 coins", "52,150 coins", "1,234,567 coins")) {
            ClientUi.snapshot("{\"economy\":{\"balance\":\"" + balance + "\"},\"leveling\":{\"level\":64}}");
            ModalShell.Nav nav = shell.nav(label -> label.length() * 6);
            assertEquals(8 + 3 + balance.indexOf(' ') * 6 + 10, nav.coins().width(), balance);
            assertEquals(nav.level().x() - 3, nav.coins().right(), balance);
            assertEquals(empty.tabs(), nav.tabs());
            assertTrue(nav.coins().width() > before);
            before = nav.coins().width();
        }
    }

    @Test
    void closeIsRedAndStandsApartFromTheSettings() {
        ModalShell shell = ModalShell.of(960, 540);
        ModalShell.Nav nav = shell.nav(UiFonts.select(minecraft.font)::width);
        for (boolean over : new boolean[] {false, true}) {
            Canvas canvas = draw(shell, "Home", over ? nav.close().x() + 5 : 0, over ? nav.close().y() + 10 : 0);
            List<Rect> red = canvas.fills.stream().filter(fill -> fill.color() == (over ? UiPalette.CLOSE_HOVER : UiPalette.CLOSE_FILL))
                    .map(Fill::area).toList();
            assertFalse(red.isEmpty());
            for (Rect part : red) {
                assertEquals(part, part.intersect(nav.close()));
                assertTrue(part.right() < nav.close().right());
            }
        }
    }

    @Test
    void cursorReturnsAfterTheServerSwapsMenus() throws Exception {
        move(300.5, 200.25);
        cursor.save(mouse, window, 0);
        grab();
        cursor.opening(mouse, window, 1000, true);
        release();
        cursor.opened(mouse, window);
        assertCursor(300.5, 200.25);

        move(10, 20);
        cursor.opened(mouse, window);
        assertCursor(10, 20);
    }

    @Test
    void cursorIsLeftAloneWhenNoGameScreenCameBetween() throws Exception {
        move(300, 200);
        cursor.save(mouse, window, 0);
        move(320, 210);
        cursor.opening(mouse, window, 10, true);
        cursor.opened(mouse, window);
        assertCursor(320, 210);
    }

    @ParameterizedTest(name = "after {0} ms at {1}x{2}, menu {3}")
    @CsvSource({"1001, 1920, 1080, true", "10, 1280, 1080, true", "10, 1920, 720, true", "10, 1920, 1080, false"})
    void outdatedCursorIsNotRestored(long age, int width, int height, boolean menu) throws Exception {
        move(300, 200);
        cursor.save(mouse, window, 0);
        grab();
        resize(width, height);
        cursor.opening(mouse, window, age, menu);
        release();
        cursor.opened(mouse, window);
        assertCursor(960, 540);

        resize(1920, 1080);
        grab();
        cursor.opening(mouse, window, 20, true);
        release();
        cursor.opened(mouse, window);
        assertCursor(960, 540);
    }

    @Test
    void screenEventsKeepTheCursorAcrossAServerSwap() throws Exception {
        move(300, 200);
        swapScreens(new BetterUiScreen(Tab.OVERVIEW), new BetterUiScreen(Tab.EVENTS));
        assertCursor(300, 200);

        swapScreens(new BetterUiScreen(Tab.OVERVIEW), new PauseScreen(true));
        assertCursor(960, 540);
    }

    // The pause screen stands in for the mod list, which needs a running game.
    @Test
    void settingsReturnToTheirParentWithoutMovingTheCursor() throws Exception {
        for (Screen parent : List.of(new BetterUiScreen(Tab.OVERVIEW), new PauseScreen(true))) {
            BetterUiConfigScreen settings = new BetterUiConfigScreen(parent);
            move(300, 200);
            replaceScreen(parent, settings);
            assertCursor(300, 200);

            set(Screen.class, settings, "minecraft", minecraft);
            settings.onClose();
            assertSame(parent, SHOWN.getLast());
            move(320, 210);
            replaceScreen(settings, parent);
            assertCursor(320, 210);

            grab();
            openFromGame(new BetterUiScreen(Tab.OVERVIEW));
            assertCursor(960, 540);
        }
    }

    @Test
    void settingsKeepTheCursorAcrossAServerSwap() throws Exception {
        move(300, 200);
        swapScreens(new BetterUiConfigScreen(new BetterUiScreen(Tab.OVERVIEW)), new BetterUiScreen(Tab.EVENTS));
        assertCursor(300, 200);
    }

    @Test
    void closeButtonForgetsTheCursor() throws Exception {
        ModalShell shell = ModalShell.of(960, 540);
        move(300, 200);
        shell.click(shell.x() + shell.width() - 4, shell.y() + 13,
                () -> ClientUi.onScreenClosing(new ScreenEvent.Closing(new BetterUiScreen(Tab.OVERVIEW))), UNEXPECTED);
        grab();
        BetterUiScreen next = new BetterUiScreen(Tab.OVERVIEW);
        ClientUi.onScreenOpening(new ScreenEvent.Opening(null, next));
        release();
        ClientUi.onScreenInit(new ScreenEvent.Init.Post(next, List.of(), listener -> { }, listener -> { }));
        assertCursor(960, 540);
    }

    @Test
    void menuTabKeepsTheOldMenuOnScreenUntilTheNextOneOpens() throws Exception {
        NativeMenuScreen screen = openMenu();
        clickTab("Shop");

        assertEquals(List.of(CONTAINER_ID, "economy"), SENT);
        assertSame(minecraft.player.inventoryMenu, minecraft.player.containerMenu);
        assertSame(screen, minecraft.screen);
        assertEquals(List.of(), SHOWN);

        tick(59);
        assertEquals(List.of(), SHOWN);
        tick(1);
        assertEquals(1, SHOWN.size());
        assertNull(SHOWN.getFirst());
    }

    @Test
    void openedMenuIsNotClosedByTheTimeout() throws Exception {
        openMenu();
        clickTab("Shop");
        minecraft.screen = new BetterUiScreen(Tab.OVERVIEW);
        tick(200);
        assertEquals(List.of(), SHOWN);
    }

    @Test
    void menuTabLeavesTheHubOpen() throws Exception {
        openMenu();
        minecraft.player.containerMenu = minecraft.player.inventoryMenu;
        minecraft.screen = new BetterUiScreen(Tab.OVERVIEW);
        clickTab("Shop");
        tick(200);
        assertEquals(List.of("economy"), SENT);
        assertEquals(List.of(), SHOWN);
    }

    @ParameterizedTest
    @EnumSource(UiStyle.class)
    void hubTabReplacesTheMenuDirectlyInEveryStyle(UiStyle style) throws Exception {
        use(style);
        openMenu();
        clickTab("Events");
        assertEquals(List.of("snapshot", CONTAINER_ID), SENT);
        assertSame(minecraft.player.inventoryMenu, minecraft.player.containerMenu);
        assertEquals(1, SHOWN.size());
        assertTrue(SHOWN.getFirst() instanceof BetterUiScreen);
    }

    @Test
    void pillsShowWheneverTheyStayReadable() {
        for (int width = 214; width <= 1280; width++) {
            ModalShell.Nav nav = ModalShell.of(width, 240).nav(label -> label.length() * 6);
            assertTrue(nav.coins() != null ? nav.scale() >= 0.5 : width < 320, "pills at " + width + " with scale " + nav.scale());
        }
    }

    @Test
    void headerFollowsTheLatestSnapshot() {
        ClientUi.snapshot("{\"economy\":{\"balance\":\"$1,234.00\"},\"leveling\":{\"level\":12},"
                + "\"rank\":{\"prefix\":\"&d[Patreon] \"},\"lagwatch\":{\"tps\":19.5}}");
        assertEquals(new HeaderStats("$1,234.00", "Lv. 12", "&d[Patreon] ", 19.5), ClientUi.header());
        ClientUi.snapshot("{\"lagwatch\":{\"tps\":\"fast\"}}");
        assertEquals(HeaderStats.EMPTY, ClientUi.header());
        ClientUi.snapshot("{\"economy\":{\"balance\":\"$5.00\"}}");
        assertEquals(new HeaderStats("$5.00", "", ""), ClientUi.header());
        ClientUi.snapshot("[]");
        assertEquals(HeaderStats.EMPTY, ClientUi.header());
        ClientUi.snapshot("{");
        assertEquals(HeaderStats.EMPTY, ClientUi.header());
    }

    private void swapScreens(Screen from, Screen to) throws Exception {
        ClientUi.onScreenClosing(new ScreenEvent.Closing(from));
        grab();
        openFromGame(to);
    }

    private void openFromGame(Screen screen) throws Exception {
        ClientUi.onScreenOpening(new ScreenEvent.Opening(null, screen));
        release();
        ClientUi.onScreenInit(new ScreenEvent.Init.Post(screen, List.of(), listener -> { }, listener -> { }));
    }

    // Minecraft.setScreen announces the new screen before it closes the old one, and keeps the mouse free.
    private static void replaceScreen(Screen from, Screen to) {
        ClientUi.onScreenOpening(new ScreenEvent.Opening(from, to));
        ClientUi.onScreenClosing(new ScreenEvent.Closing(from));
        ClientUi.onScreenInit(new ScreenEvent.Init.Post(to, List.of(), listener -> { }, listener -> { }));
    }

    private void use(UiStyle style) {
        ChatConfig.set(directory.resolve("betterui-client.json"), ChatConfig.DEFAULTS.withStyle(style));
    }

    private static int advance(UiStyle style) {
        return style == UiStyle.MODERN ? MODERN_ADVANCE : DEFAULT_ADVANCE;
    }

    private static NativeMenuScreen openMenu() throws Exception {
        LocalPlayer player = allocate(LocalPlayer.class);
        Inventory inventory = new Inventory(player);
        set(Player.class, player, "inventory", inventory);
        set(Player.class, player, "inventoryMenu", new InventoryMenu(inventory, false, player));
        set(LocalPlayer.class, player, "connection", allocate(ShellConnection.class));
        ChestMenu menu = new ChestMenu(MenuType.GENERIC_9x6, CONTAINER_ID, inventory, new SimpleContainer(54), 6);
        player.containerMenu = menu;
        minecraft.player = player;
        NativeMenuScreen screen = new NativeMenuScreen(menu, Component.literal("RTP Hub"), MenuKind.RTP);
        minecraft.screen = screen;
        return screen;
    }

    private static void clickTab(String label) {
        ModalShell shell = ModalShell.of(960, 540);
        clickCenter(shell, shell.nav(UiFonts.select(minecraft.font)::width).tabs().get(ModalShell.labels().indexOf(label)), UNEXPECTED, UNEXPECTED);
    }

    private static void clickCenter(ModalShell shell, Rect area, Runnable close, Runnable settings) {
        assertTrue(shell.click(area.x() + area.width() / 2.0, area.y() + area.height() / 2.0, close, settings));
    }

    private static Canvas draw(ModalShell shell, String active, int mouseX, int mouseY) {
        Canvas canvas = new Canvas();
        shell.draw(canvas, minecraft.font, active, mouseX, mouseY);
        return canvas;
    }

    private static Tab shownTab(Screen screen) throws ReflectiveOperationException {
        return (Tab) field(BetterUiScreen.class, "tab").get(screen);
    }

    private static void tick(int count) {
        for (int i = 0; i < count; i++) {
            ClientUi.closeUnansweredMenu(new ClientTickEvent.Post());
        }
    }

    private void resize(int width, int height) throws Exception {
        set(Window.class, window, "width", width);
        set(Window.class, window, "height", height);
    }

    private void move(double x, double y) throws Exception {
        set(MouseHandler.class, mouse, "xpos", x);
        set(MouseHandler.class, mouse, "ypos", y);
    }

    // Vanilla centers the cursor both when the game takes the mouse and when a screen gets it back.
    private void grab() throws Exception {
        set(MouseHandler.class, mouse, "mouseGrabbed", true);
        move(960, 540);
    }

    private void release() throws Exception {
        set(MouseHandler.class, mouse, "mouseGrabbed", false);
        move(960, 540);
    }

    private void assertCursor(double x, double y) {
        assertEquals(x, mouse.xpos());
        assertEquals(y, mouse.ypos());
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

    private record Drawn(Font font, String text, float x, float width, int color) {
    }

    private record Fill(Rect area, int color) {
    }

    private static final class Canvas extends GuiGraphics {
        private final List<Drawn> texts = new ArrayList<>();
        private final List<Fill> fills = new ArrayList<>();
        private final List<Rect> gradients = new ArrayList<>();

        private Canvas() {
            super(minecraft, null);
        }

        @Override
        public int guiWidth() {
            return 960;
        }

        @Override
        public int guiHeight() {
            return 540;
        }

        @Override
        public void drawManaged(Runnable drawing) {
            drawing.run();
        }

        @Override
        public void fill(int minX, int minY, int maxX, int maxY, int color) {
            Matrix4f pose = pose().last().pose();
            int left = (int) Math.floor(pose.m00() * minX + pose.m30());
            int top = (int) Math.floor(pose.m11() * minY + pose.m31());
            int right = (int) Math.ceil(pose.m00() * maxX + pose.m30());
            int bottom = (int) Math.ceil(pose.m11() * maxY + pose.m31());
            fills.add(new Fill(new Rect(left, top, right - left, bottom - top), color));
        }

        @Override
        public void fillGradient(int minX, int minY, int maxX, int maxY, int from, int to) {
            gradients.add(new Rect(minX, minY, maxX - minX, maxY - minY));
        }

        @Override
        public int drawString(Font font, String text, int x, int y, int color, boolean shadow) {
            Matrix4f pose = pose().last().pose();
            texts.add(new Drawn(font, text, pose.m00() * x + pose.m30(), pose.m00() * font.width(text), color));
            return 0;
        }
    }

    private static final class Glyphs extends FontSet {
        private final int advance;

        private Glyphs(ResourceLocation id) {
            super(null, id);
            advance = id.equals(Style.DEFAULT_FONT) ? DEFAULT_ADVANCE : MODERN_ADVANCE;
        }

        @Override
        public GlyphInfo getGlyphInfo(int character, boolean filterFishyGlyphs) {
            return new Glyph(advance);
        }
    }

    private record Glyph(float advance) implements GlyphInfo {
        @Override
        public float getAdvance() {
            return advance;
        }

        @Override
        public BakedGlyph bake(Function<SheetGlyphInfo, BakedGlyph> stitcher) {
            throw new UnsupportedOperationException();
        }
    }

    private static final class ShellMinecraft extends Minecraft {
        private ShellMinecraft() {
            super(null);
        }

        @Override
        public void setScreen(Screen next) {
            SHOWN.add(next);
        }
    }

    private static final class ShellConnection extends ClientPacketListener {
        private ShellConnection() {
            super(null, null, null);
        }

        @Override
        public CommandDispatcher<SharedSuggestionProvider> getCommands() {
            CommandDispatcher<SharedSuggestionProvider> commands = new CommandDispatcher<>();
            for (String command : serverCommands) {
                commands.register(LiteralArgumentBuilder.<SharedSuggestionProvider>literal(command).executes(context -> 1));
            }
            return commands;
        }

        @Override
        public boolean hasChannel(ResourceLocation payloadId) {
            return serverHasBetterUi;
        }

        @Override
        public void sendCommand(String command) {
            SENT.add(command);
        }

        @Override
        public void send(Packet<?> packet) {
            SENT.add(packet instanceof ServerboundContainerClosePacket close ? close.getContainerId() : "snapshot");
        }
    }
}
