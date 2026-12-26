package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.SheetGlyphInfo;
import com.mojang.blaze3d.vertex.PoseStack;
import com.senne.betterui.HubLayout.Rect;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import sun.misc.Unsafe;

class RtpViewTest {
    private static final Rect LARGE = new Rect(30, 40, 660, 350);
    private static final String READY = "Balance: $500\nLevel: 4\nReady to teleport";
    private static final String PAID = "Price: $250\nCooldown: 5m\nClick to teleport";
    private static final String FREE = "Price: free\nCooldown: none\nClick to teleport";
    private static final int RANDOM = 20;
    private static final int NOTHING = -1;

    private final RtpView view = new RtpView(() -> "minecraft:the_nether");

    @Test
    void theHeroAndCardsHaveTheirDesignedSizes() {
        MenuLayout layout = arrange(LARGE, hub(READY, PAID));
        assertEquals(new MenuLayout.Cell(22, 440, 40, 250, 170), cell(layout, 22));
        assertEquals(new MenuLayout.Cell(24, 440, 220, 250, 170), cell(layout, 24));
        MenuLayout.Cell random = cell(layout, RANDOM);
        assertTrue(new Rect(30, 40, 400, 350).contains(random.x(), random.y()));
        assertTrue(random.width() > 350 && random.height() >= 50, "random is the big button: " + random);
        assertNull(view.searchFrame());
        assertNull(layout.pager());
    }

    @Test
    void aPaidRandomTeleportIsForwardedOnlyByItsConfirmButton() {
        List<MenuEntry> hub = hub(READY, PAID);
        assertNull(cell(arrange(LARGE, hub), RtpView.CONFIRM));
        assertEquals(NOTHING, view.press(RANDOM, 0, false));
        assertNotNull(cell(arrange(LARGE, hub), RtpView.CONFIRM));
        assertEquals(RANDOM, view.press(RtpView.CONFIRM, 0, false));
        assertEquals(NOTHING, view.press(RtpView.CONFIRM, 0, false), "one confirmation pays once");
        assertNull(cell(arrange(LARGE, hub), RtpView.CONFIRM));
    }

    @Test
    void aPaidDestinationIsSelectedThenOfferedThenConfirmed() {
        List<MenuEntry> picker = picker(45, PAID);
        MenuLayout before = arrange(LARGE, picker);
        assertNull(cell(before, RtpView.TELEPORT));
        assertEquals(NOTHING, view.press(RtpView.TELEPORT, 0, false));
        assertEquals(NOTHING, view.press(7, 0, false));
        assertNull(cell(arrange(LARGE, picker), RtpView.CONFIRM));
        assertEquals(NOTHING, view.press(RtpView.TELEPORT, 0, false));
        assertNotNull(cell(arrange(LARGE, picker), RtpView.CONFIRM));
        assertEquals(7, view.press(RtpView.CONFIRM, 0, false));
    }

    @Test
    void aFreeTeleportNeedsNoConfirmation() {
        arrange(LARGE, hub(READY, FREE));
        assertEquals(RANDOM, view.press(RANDOM, 0, false));

        List<MenuEntry> picker = picker(3, FREE);
        arrange(LARGE, picker);
        assertEquals(NOTHING, view.press(1, 0, false), "selecting never teleports");
        arrange(LARGE, picker);
        assertEquals(1, view.press(RtpView.TELEPORT, 0, false));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Click to teleport", "Price: $0\nClick to teleport", "Price: free trial\nClick to teleport"})
    void aPriceThatIsNotClearlyFreeIsConfirmed(String lore) {
        arrange(LARGE, hub(READY, lore));
        assertEquals(NOTHING, view.press(RANDOM, 0, false));
        assertNotNull(cell(arrange(LARGE, hub(READY, lore)), RtpView.CONFIRM));
    }

    @Test
    void pressingTheSameSpotOrButtonAgainNeverConfirms() {
        List<MenuEntry> hub = hub(READY, PAID);
        MenuLayout.Cell button = cell(arrange(LARGE, hub), RANDOM);
        for (int press = 0; press < 5; press++) {
            assertEquals(NOTHING, view.press(RANDOM, 0, false));
            assertEquals(button, cell(arrange(LARGE, hub), RANDOM), "the button stays under the pointer");
        }
        List<MenuEntry> picker = picker(45, PAID);
        arrange(LARGE, picker);
        for (int press = 0; press < 5; press++) {
            assertEquals(NOTHING, view.press(7, 0, false));
            arrange(LARGE, picker);
        }
        for (int press = 0; press < 5; press++) {
            assertEquals(NOTHING, view.press(RtpView.TELEPORT, 0, false));
            arrange(LARGE, picker);
        }
    }

    @ParameterizedTest
    @CsvSource({"0, true", "1, false", "1, true", "2, false", "-1, false", "8, true"})
    void onlyAPlainLeftClickSelectsArmsOrConfirms(int button, boolean shift) {
        List<MenuEntry> hub = hub(READY, PAID);
        arrange(LARGE, hub);
        assertEquals(NOTHING, view.press(RANDOM, button, shift));
        assertNull(cell(arrange(LARGE, hub), RtpView.CONFIRM));
        view.press(RANDOM, 0, false);
        arrange(LARGE, hub);
        assertEquals(NOTHING, view.press(RtpView.CONFIRM, button, shift));

        arrange(LARGE, hub(READY, FREE));
        assertEquals(NOTHING, view.press(RANDOM, button, shift));

        List<MenuEntry> picker = picker(9, FREE);
        arrange(LARGE, picker);
        assertEquals(NOTHING, view.press(3, button, shift));
        assertNull(cell(arrange(LARGE, picker), RtpView.TELEPORT));
        view.press(3, 0, false);
        arrange(LARGE, picker);
        assertEquals(NOTHING, view.press(RtpView.TELEPORT, button, shift));
    }

    @Test
    void anyChangeOfTheHubDropsTheConfirmation() {
        String dearer = PAID.replace("$250", "$900");
        for (List<MenuEntry> changed : List.of(hub(READY, dearer), hub(READY.replace("$500", "$100"), PAID),
                hub("Ready in 1m 5s", PAID), picker(45, PAID), List.<MenuEntry>of())) {
            armHub();
            assertNull(cell(arrange(LARGE, changed), RtpView.CONFIRM));
            assertEquals(NOTHING, view.press(RtpView.CONFIRM, 0, false));
        }
    }

    @Test
    void anyChangeOfThePickerDropsTheConfirmation() {
        armPicker();
        List<MenuEntry> dearer = picker(45, PAID.replace("$250", "$900"));
        assertUnconfirmed(view.arrange(LARGE, dearer, "", 0));

        armPicker();
        assertUnconfirmed(view.arrange(LARGE, picker(45, PAID), "biome", 0));

        armPicker();
        view.press(8, 0, false);
        assertUnconfirmed(view.arrange(LARGE, picker(45, PAID), "", 0));

        armPicker();
        view.press(RtpView.CANCEL, 0, false);
        assertUnconfirmed(view.arrange(LARGE, picker(45, PAID), "", 0));

        armPicker();
        assertUnconfirmed(view.arrange(LARGE, hub(READY, PAID), "", 0));
    }

    @Test
    void turningTheLocalPageDropsTheConfirmationButKeepsTheSelection() {
        Rect compact = new Rect(0, 0, 364, 172);
        List<MenuEntry> picker = picker(45, PAID);
        view.arrange(compact, picker, "", 0);
        view.press(2, 0, false);
        view.arrange(compact, picker, "", 0);
        view.press(RtpView.TELEPORT, 0, false);
        assertNotNull(cell(view.arrange(compact, picker, "", 0), RtpView.CONFIRM));
        MenuLayout turned = view.arrange(compact, picker, "", 1);
        assertEquals(1, turned.page());
        assertNotNull(cell(turned, RtpView.TELEPORT));
        assertUnconfirmed(turned);
    }

    @Test
    void resetDropsTheConfirmationBeforeTheNextArrange() {
        armPicker();
        view.reset();
        assertEquals(NOTHING, view.press(RtpView.CONFIRM, 0, false));
        assertUnconfirmed(arrange(LARGE, picker(45, PAID)));
    }

    @Test
    void aDestinationThatIsReplacedOrFilteredOutIsNoLongerSelected() {
        List<MenuEntry> picker = picker(45, PAID);
        arrange(LARGE, picker);
        view.press(7, 0, false);
        assertNotNull(cell(arrange(LARGE, picker), RtpView.TELEPORT));
        assertNotNull(cell(view.arrange(LARGE, picker, "biome 7", 0), RtpView.TELEPORT));
        assertNull(cell(view.arrange(LARGE, picker, "biome 12", 0), RtpView.TELEPORT));

        arrange(LARGE, picker);
        view.press(7, 0, false);
        List<MenuEntry> replaced = new ArrayList<>(picker);
        replaced.set(7, card(7, "Other Biome", "Biome from Minecraft\n" + PAID));
        assertNull(cell(arrange(LARGE, replaced), RtpView.TELEPORT));
    }

    @Test
    void randomTeleportCannotBePressedWhileItIsUnavailable() {
        arrange(LARGE, hub("Ready in 1m 5s", FREE));
        assertEquals(NOTHING, view.press(RANDOM, 0, false));
        List<MenuEntry> disabled = new ArrayList<>(hub(READY, FREE));
        disabled.set(1, card(RANDOM, "Random teleport disabled", ""));
        arrange(LARGE, disabled);
        assertEquals(NOTHING, view.press(RANDOM, 0, false));
        assertUnconfirmed(arrange(LARGE, disabled));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void serverControlsAreForwardedUnchanged(int button) {
        arrange(LARGE, hub(READY, PAID));
        for (int slot : new int[]{22, 24, 40}) {
            assertEquals(slot, view.press(slot, button, false));
            assertEquals(NOTHING, view.press(slot, button, true));
        }
        arrange(LARGE, picker(45, PAID));
        for (int slot : new int[]{45, 46, 48, 50, 52, 53}) {
            assertEquals(slot, view.press(slot, button, false));
            assertEquals(NOTHING, view.press(slot, button, true));
        }
        assertEquals(NOTHING, view.press(49, button, false), "the page label is no button");
    }

    @Test
    void missingControlsAreNeitherShownNorForwarded() {
        List<MenuEntry> single = picker(3, PAID).stream().filter(entry -> !Set.of(46, 48, 50, 52).contains(entry.slot())).toList();
        MenuLayout layout = arrange(LARGE, single);
        for (int slot : new int[]{46, 48, 50, 52}) {
            assertNull(cell(layout, slot));
            assertEquals(NOTHING, view.press(slot, 0, false));
        }
        assertEquals(cell(arrange(LARGE, picker(45, PAID)), 53), cell(layout, 53), "close stays under the pointer");
    }

    @Test
    void aHalfUpdatedMenuOffersNothing() {
        List<MenuEntry> half = List.of(card(RANDOM, "Badlands", PAID), card(22, "Beach", PAID), card(24, "Structures", ""));
        MenuLayout layout = arrange(LARGE, half);
        assertEquals(List.of(), layout.cells());
        assertNull(view.searchFrame());
        for (int slot : new int[]{RANDOM, 22, 24, 45, RtpView.TELEPORT, RtpView.CONFIRM}) {
            assertEquals(NOTHING, view.press(slot, 0, false));
        }
    }

    @Test
    void anEmptyListShowsItsNoticeWithoutOfferingIt() {
        List<MenuEntry> empty = new ArrayList<>(picker(0, PAID));
        empty.add(card(22, "Nothing to show", ""));
        assertNotNull(cell(arrange(LARGE, empty), 22));
        assertEquals(NOTHING, view.press(22, 0, false));
        assertNull(cell(arrange(LARGE, empty), RtpView.TELEPORT));
    }

    @Test
    void aFullListFitsOnePageOfTheLargeWindow() {
        MenuLayout layout = arrange(LARGE, picker(45, PAID));
        assertEquals(1, layout.pages());
        assertNull(layout.pager());
        assertEquals(45, layout.cells().stream().filter(cell -> cell.slot() < 45).count());
        assertEquals(FlatButton.HEIGHT, view.searchFrame().height());
    }

    @Test
    void searchMatchesEveryWordInNameOrLore() {
        List<MenuEntry> picker = picker(45, PAID);
        assertEquals(List.of(12), destinations(view.arrange(LARGE, picker, "  MINECRAFT 12 ", 0)));
        assertEquals(List.of(), destinations(view.arrange(LARGE, picker, "biome nowhere", 0)));
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "524, 238", "364, 172", "300, 160"})
    void everyDestinationIsReachableAndNothingOverlaps(int width, int height) {
        Rect area = new Rect(17, 23, width, height);
        assertApart(area, arrange(area, hub(READY, PAID)), null);
        view.press(RANDOM, 0, false);
        assertApart(area, arrange(area, hub(READY, PAID)), null);
        for (int count : new int[]{0, 1, 13, 45}) {
            List<MenuEntry> picker = picker(count, PAID);
            Set<Integer> reached = new HashSet<>();
            int pages = view.arrange(area, picker, "", 0).pages();
            for (int page = 0; page < pages; page++) {
                MenuLayout layout = view.arrange(area, picker, "", page);
                assertEquals(page, layout.page());
                assertEquals(pages > 1, layout.pager() != null);
                reached.addAll(destinations(layout));
                if (!destinations(layout).isEmpty()) {
                    view.press(destinations(layout).getFirst(), 0, false);
                    view.arrange(area, picker, "", page);
                    view.press(RtpView.TELEPORT, 0, false);
                    layout = view.arrange(area, picker, "", page);
                    assertNotNull(cell(layout, RtpView.CONFIRM));
                }
                assertApart(area, layout, view.searchFrame());
            }
            assertEquals(count, reached.size());
            assertEquals(pages - 1, view.arrange(area, picker, "", 99).page());
            assertEquals(0, view.arrange(area, picker, "", -5).page());
        }
    }

    @ParameterizedTest
    @CsvSource({"0, 0", "1, 1", "60, 30", "5, 350", "660, 4"})
    void aCollapsedWindowKeepsEverythingInside(int width, int height) throws Exception {
        Rect area = new Rect(9, 11, width, height);
        for (List<MenuEntry> menu : List.of(hub(READY, PAID), picker(45, PAID))) {
            assertApart(area, arrange(area, menu), view.searchFrame());
            assertInside(area, draw());
        }
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "524, 238", "364, 172", "300, 160"})
    void drawingStaysInsideTheAreaAndShowsThePrice(int width, int height) throws Exception {
        Rect area = new Rect(17, 23, width, height);
        String longName = "A Remarkably Long Destination Name That Never Fits";
        List<MenuEntry> hub = hub(READY, PAID);
        arrange(area, hub);
        Canvas canvas = draw();
        assertInside(area, canvas);
        assertTrue(canvas.shows("The Nether"));
        assertTrue(canvas.shows("$250"));
        assertTrue(canvas.shows("warmup"));
        view.press(RANDOM, 0, false);
        arrange(area, hub);
        canvas = draw();
        assertInside(area, canvas);
        assertTrue(canvas.shows("Confirm") && canvas.shows("Cancel"));

        List<MenuEntry> picker = new ArrayList<>(picker(45, PAID));
        picker.set(0, card(0, longName, "Biome from " + longName + "\n" + PAID));
        arrange(area, picker);
        assertInside(area, draw());
        view.press(0, 0, false);
        arrange(area, picker);
        view.press(RtpView.TELEPORT, 0, false);
        arrange(area, picker);
        canvas = draw();
        assertInside(area, canvas);
        assertTrue(canvas.shows("$250"));
        assertTrue(canvas.shows("warmup"));

        view.arrange(area, picker, "nowhere", 0);
        assertTrue(draw().shows("Not on this page"));
        view.arrange(area, picker.stream().filter(entry -> entry.slot() != 46).toList(), "nowhere", 0);
        assertTrue(draw().shows("Nothing matches"));
    }

    @Test
    void theCountdownReplacesTheRandomLabel() throws Exception {
        arrange(LARGE, hub("Ready in 1m 5s", PAID));
        Canvas canvas = draw();
        assertTrue(canvas.shows("Ready in 1m 5s"));
        assertFalse(canvas.shows("Random teleport"));
        assertEquals(1, canvas.texts.stream().filter(text -> text.contains("Ready in")).count(), "the countdown is shown once");
    }

    @Test
    void theSelectedDestinationIsMarkedInItsRow() throws Exception {
        List<MenuEntry> picker = picker(45, PAID);
        arrange(LARGE, picker);
        assertFalse(draw().shows("› Biome"));
        view.press(7, 0, false);
        arrange(LARGE, picker);
        Canvas canvas = draw();
        assertTrue(canvas.shows("› Biome 7"));
        assertEquals(1, canvas.texts.stream().filter(text -> text.contains("› Biome")).count());
    }

    @Test
    void goldIsKeptForCoinAmounts() throws Exception {
        for (String terms : List.of(PAID, FREE, "Click to teleport")) {
            boolean paid = terms.equals(PAID);
            arrange(LARGE, hub(READY, terms));
            assertEquals(paid ? List.of("$250") : List.of(), draw().gold);
            List<MenuEntry> picker = picker(3, terms);
            arrange(LARGE, picker);
            view.press(1, 0, false);
            arrange(LARGE, picker);
            assertEquals(paid, draw().gold.contains("$250"));
            assertTrue(draw().gold.stream().allMatch("$250"::equals));
        }
    }

    @Test
    void onlyTheNextStepIsASolidCyanButton() throws Exception {
        List<MenuEntry> hub = hub(READY, PAID);
        assertPrimary(arrange(LARGE, hub), RANDOM, "Random teleport");
        view.press(RANDOM, 0, false);
        assertPrimary(arrange(LARGE, hub), RtpView.CONFIRM, "Confirm: pay $250");
        assertEquals(UiPalette.TEXT, draw().colors.get("Cancel"));

        List<MenuEntry> picker = picker(45, PAID);
        arrange(LARGE, picker);
        view.press(7, 0, false);
        assertPrimary(arrange(LARGE, picker), RtpView.TELEPORT, "Teleport");
        view.press(RtpView.TELEPORT, 0, false);
        assertPrimary(arrange(LARGE, picker), RtpView.CONFIRM, "Confirm: pay $250");

        arrange(LARGE, hub("Ready in 1m 5s", PAID));
        assertEquals(List.of(), draw().cyan, "there is no next step during the cooldown");
    }

    private void assertPrimary(MenuLayout layout, int slot, String label) throws Exception {
        MenuLayout.Cell button = cell(layout, slot);
        Canvas resting = draw();
        assertEquals(List.of(new Rect(button.x() + 2, button.y() + 2, button.width() - 4, button.height() - 4)), resting.cyan);
        assertEquals(UiPalette.BACKDROP, resting.colors.get(label));
        assertTrue(draw(slot).cyan.contains(new Rect(button.x(), button.y(), button.width(), 1)), "hovering draws a ring");
    }

    private void armHub() {
        arrange(LARGE, hub(READY, PAID));
        view.press(RANDOM, 0, false);
        assertNotNull(cell(arrange(LARGE, hub(READY, PAID)), RtpView.CONFIRM));
    }

    private void armPicker() {
        List<MenuEntry> picker = picker(45, PAID);
        arrange(LARGE, picker);
        view.press(7, 0, false);
        arrange(LARGE, picker);
        view.press(RtpView.TELEPORT, 0, false);
        assertNotNull(cell(arrange(LARGE, picker), RtpView.CONFIRM));
    }

    private void assertUnconfirmed(MenuLayout layout) {
        assertNull(cell(layout, RtpView.CONFIRM));
        assertEquals(NOTHING, view.press(RtpView.CONFIRM, 0, false));
    }

    private MenuLayout arrange(Rect area, List<MenuEntry> entries) {
        return view.arrange(area, entries, "", 0);
    }

    private static MenuLayout.Cell cell(MenuLayout layout, int slot) {
        return layout.cells().stream().filter(cell -> cell.slot() == slot).findFirst().orElse(null);
    }

    private static List<Integer> destinations(MenuLayout layout) {
        return layout.cells().stream().map(MenuLayout.Cell::slot).filter(slot -> slot < 45).toList();
    }

    private static MenuEntry card(int slot, String name, String lore) {
        return new MenuEntry(slot, name, lore, MenuKind.Role.CARD);
    }

    private static List<MenuEntry> hub(String status, String random) {
        return List.of(card(4, "Your status", status), card(RANDOM, "Random teleport", random),
                card(22, "Biomes", "Pick the biome you land in"), card(24, "Structures", "Teleport near a structure"),
                card(40, "Search", "Find a biome or structure"), new MenuEntry(49, "Close", "", MenuKind.Role.CONTROL));
    }

    private static List<MenuEntry> picker(int count, String terms) {
        List<MenuEntry> entries = new ArrayList<>();
        for (int slot = 0; slot < count; slot++) {
            entries.add(card(slot, "Biome " + slot, "Biome from Minecraft\n" + terms));
        }
        String[] controls = {"Back", "Search", "", "Previous page", "Page 2 of 3", "Next page", "", "Mod: All", "Close"};
        for (int index = 0; index < controls.length; index++) {
            if (!controls[index].isEmpty()) {
                entries.add(new MenuEntry(45 + index, controls[index], "", MenuKind.Role.CONTROL));
            }
        }
        return entries;
    }

    private static void assertApart(Rect area, MenuLayout layout, Rect search) {
        List<Rect> rects = new ArrayList<>();
        layout.cells().forEach(cell -> rects.add(new Rect(cell.x(), cell.y(), cell.width(), cell.height())));
        if (search != null) {
            rects.add(search);
        }
        if (layout.pager() != null) {
            rects.add(layout.pager());
        }
        for (int index = 0; index < rects.size(); index++) {
            Rect rect = rects.get(index);
            assertEquals(rect, rect.width() == 0 || rect.height() == 0 ? rect : rect.intersect(area), "inside " + area);
            for (Rect other : rects.subList(index + 1, rects.size())) {
                Rect shared = rect.intersect(other);
                assertTrue(shared.width() == 0 || shared.height() == 0, rect + " overlaps " + other);
            }
        }
    }

    private static void assertInside(Rect area, Canvas canvas) {
        for (Rect drawn : canvas.drawn) {
            assertEquals(drawn, drawn.width() == 0 || drawn.height() == 0 ? drawn : drawn.intersect(area), "drawn inside " + area);
        }
    }

    private Canvas draw() throws Exception {
        return draw(NOTHING);
    }

    private Canvas draw(int pointed) throws Exception {
        Field field = Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        Canvas canvas = (Canvas) ((Unsafe) field.get(null)).allocateInstance(Canvas.class);
        canvas.drawn = new ArrayList<>();
        canvas.texts = new ArrayList<>();
        canvas.gold = new ArrayList<>();
        canvas.cyan = new ArrayList<>();
        canvas.colors = new HashMap<>();
        canvas.pose = new PoseStack();
        FontSet glyphs = new Glyphs();
        view.draw(canvas, new Font(location -> glyphs, false), slot -> null, pointed);
        return canvas;
    }

    private record Glyph() implements GlyphInfo {
        @Override
        public float getAdvance() {
            return 6;
        }

        @Override
        public BakedGlyph bake(Function<SheetGlyphInfo, BakedGlyph> stitcher) {
            throw new UnsupportedOperationException();
        }
    }

    private static final class Glyphs extends FontSet {
        private Glyphs() {
            super(null, ResourceLocation.withDefaultNamespace("default"));
        }

        @Override
        public GlyphInfo getGlyphInfo(int character, boolean filterFishyGlyphs) {
            return new Glyph();
        }
    }

    // Made without its constructor, which needs a running client.
    private static final class Canvas extends GuiGraphics {
        private List<Rect> drawn;
        private List<String> texts;
        private List<String> gold;
        private List<Rect> cyan;
        private Map<String, Integer> colors;
        private PoseStack pose;

        private Canvas() {
            super(null, null);
        }

        private boolean shows(String text) {
            return texts.stream().anyMatch(shown -> shown.contains(text));
        }

        private void record(int x, int y, int width, int height) {
            Vector3f from = pose.last().pose().transformPosition(x, y, 0, new Vector3f());
            Vector3f to = pose.last().pose().transformPosition(x + width, y + height, 0, new Vector3f());
            drawn.add(new Rect((int) from.x, (int) from.y, (int) (to.x - from.x), (int) (to.y - from.y)));
        }

        @Override
        public PoseStack pose() {
            return pose;
        }

        @Override
        public void fill(int minX, int minY, int maxX, int maxY, int color) {
            record(minX, minY, maxX - minX, maxY - minY);
            if (color == UiPalette.CYAN) {
                cyan.add(drawn.getLast());
            }
        }

        @Override
        public void renderItem(ItemStack stack, int x, int y) {
            record(x, y, 16, 16);
        }

        @Override
        public int drawString(Font font, String text, int x, int y, int color, boolean shadow) {
            record(x, y, font.width(text), 8);
            texts.add(text);
            colors.put(text, color);
            if (color == UiPalette.GOLD) {
                gold.add(text);
            }
            return 0;
        }
    }
}
