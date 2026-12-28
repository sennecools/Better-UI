package com.senne.betterui;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.CommandDispatcher;
import com.senne.betterui.HubLayout.Rect;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundRenameItemPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemCooldowns;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import sun.misc.Unsafe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextPromptScreenTest {
    private static final List<String> ACTIONS = new ArrayList<>();
    private static final String PRICE = "Price for 16 items";
    private static final String CONFIRM = "take 2";
    private static Minecraft minecraft;

    private Inventory inventory;
    private SimpleContainer shop;
    private AnvilMenu anvil;

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
        minecraft = Minecraft.getInstance();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @BeforeEach
    void joinServer() throws Exception {
        LocalPlayer player = allocate(RecordingPlayer.class);
        inventory = new Inventory(player);
        set(Player.class, player, "inventory", inventory);
        set(Player.class, player, "cooldowns", new ItemCooldowns());
        set(Minecraft.class, minecraft, "timer", new DeltaTracker.Timer(20, 0, millis -> millis));
        set(LocalPlayer.class, player, "connection", allocate(RecordingConnection.class));
        anvil = new AnvilMenu(8, inventory);
        player.containerMenu = anvil;
        minecraft.player = player;
        minecraft.gameMode = new RecordingGameMode();
        minecraft.screen = null;
        shop = new SimpleContainer(36);
        ACTIONS.clear();
        Util.timeSource = System::nanoTime;
        NativeMenuScreen.openingBy(null);
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"480, 270", "667, 393", "960, 540"})
    void aPriceShowsTheItemTheAmountAndThePriceOfNow(int width, int height) throws Exception {
        askedBy("Manage listing", steak(1));
        shop.setItem(16, named(Items.SUNFLOWER, "Change price", "Now: 20 coins for 16 items"));
        TextPromptScreen prompt = ready(PRICE, "20", width, height);
        ViewCanvas canvas = draw(prompt);

        for (String text : List.of(PRICE, "A buyer gets", "x16", "Steak", "and pays", "20", "coins", "Now 20 coins", "Confirm", "Cancel")) {
            assertTrue(canvas.shows(text), text);
        }
        assertEquals(3, canvas.stacks.size());
        assertEquals(1, canvas.icons(ShopArt.Icon.COIN).size());
        Rect frame = (Rect) field(TextPromptScreen.class, "inputFrame").get(prompt);
        List<Rect> selected = canvas.fills.stream().filter(fill -> fill.color() == 0xFF0000FF).map(ViewCanvas.Fill::area).toList();
        assertFalse(selected.isEmpty());
        selected.forEach(area -> assertEquals(area, area.intersect(frame), "the selection leaves its field"));
        PageFrame.Answers answers = PageFrame.of(ModalShell.of(width, height).content()).answers();
        assertEquals(List.of(answers.yes(), answers.no()), List.of(button(prompt, "Confirm"), button(prompt, "Cancel")));
        canvas.assertInside(box(prompt));
        canvas.assertTextsApart();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "Sell an item, Unit price, LIGHT_GRAY",
            "Listing, Buy how many?, BARRIER",
            "New Coinflip, Stake amount, HEAD",
            "Marketplace, Search, STEAK"
    })
    void withoutARealItemOnlyTheQuestionStands(String menu, String question, String shown) throws Exception {
        askedBy(menu, switch (shown) {
            case "LIGHT_GRAY" -> named(Items.LIGHT_GRAY_STAINED_GLASS_PANE, "Choose an item", "Click one in your inventory");
            case "BARRIER" -> named(Items.BARRIER, "No longer available");
            case "HEAD" -> named(Items.PLAYER_HEAD, "Balance: 100 coins");
            default -> steak(1);
        });
        ViewCanvas canvas = draw(ready(question, "", 667, 393));
        assertEquals(List.of(), canvas.stacks);
        assertTrue(canvas.shows(question));
        assertFalse(canvas.joined().contains("coins"));
    }

    @Test
    void theSizeOfTheIconIsNotAnAmount() throws Exception {
        askedBy("Listing", steak(64));
        ViewCanvas canvas = draw(ready("Buy how many?", "1", 667, 393));
        assertEquals(1, canvas.stacks.size());
        assertFalse(canvas.joined().contains("x64"));
        assertTrue(canvas.shows("You buy"));
        assertEquals(List.of(), canvas.icons(ShopArt.Icon.COIN));
    }

    @Test
    void aSingleCoinDoesNotNameTheCurrency() throws Exception {
        askedBy("Manage listing", steak(1));
        shop.setItem(16, named(Items.SUNFLOWER, "Change price", "Now: 1 coin each"));
        ViewCanvas canvas = draw(ready("Price for 1 item", "1", 667, 393));
        assertTrue(canvas.shows("Now 1 coin"));
        assertFalse(canvas.shows("coin"));
        assertEquals(1, canvas.stacks.size());
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"480, 270", "667, 393", "960, 540"})
    void aLongPriceStaysWhollyInSight(int width, int height) throws Exception {
        askedBy("Manage listing", steak(1));
        TextPromptScreen prompt = ready(PRICE, "20", width, height);
        float before = draw(prompt).text("20").scale();
        type(prompt, "1234567890.25");
        ViewCanvas canvas = draw(prompt);
        assertTrue(canvas.text("1234567890.25").scale() < before);
        canvas.assertInside(box(prompt));
        canvas.assertTextsApart();
    }

    @Test
    void nothingIsSentBeforeTheServersTextIsHere() throws Exception {
        TextPromptScreen prompt = new TextPromptScreen(anvil, Component.literal("Shop name"));
        prompt.init(minecraft, 667, 393);
        assertTrue(draw(prompt).shows("Loading..."));
        EditBox input = input(prompt);
        prompt.mouseClicked(input.getX() + 1, input.getY() + 1, 0);
        prompt.keyPressed(InputConstants.KEY_HOME, 0, 0);
        prompt.charTyped('x', 0);
        enter(prompt);
        assertEquals(List.of(), ACTIONS);
    }

    @Test
    void aClickInTheLargeTextPutsTheCursorThere() throws Exception {
        TextPromptScreen prompt = ready("Quantity", "1234", 960, 540);
        ViewCanvas.Text shown = draw(prompt).text("1234");
        assertTrue(shown.scale() > 1);
        prompt.mouseClicked(shown.area().x() + shown.area().width() / 2.0 + 1, shown.area().y() + 2, 0);
        prompt.charTyped('0', 0);
        assertEquals("12034", input(prompt).getValue());
    }

    @Test
    void theServersErrorReplacesTheHint() throws Exception {
        TextPromptScreen prompt = ready("Quantity", "0", 480, 270);
        assertTrue(draw(prompt).shows("Enter to confirm, Esc to cancel"));
        String error = "Enter a whole number from 1 to 64";
        fill("0", named(Items.BARRIER, error));
        ViewCanvas canvas = draw(prompt);
        assertEquals(UiPalette.RED, canvas.color(error));
        assertFalse(canvas.shows("Enter to confirm, Esc to cancel"));
        canvas.assertInside(box(prompt));
    }

    @Test
    void enterConfirmsOnceAndOnlyInItsOwnMenu() throws Exception {
        TextPromptScreen prompt = ready("Quantity", "5", 667, 393);
        minecraft.player.containerMenu = new AnvilMenu(9, inventory);
        enter(prompt);
        assertEquals(List.of(), ACTIONS);

        minecraft.player.containerMenu = anvil;
        prompt.keyPressed(InputConstants.KEY_RETURN, 0, 0);
        prompt.keyPressed(InputConstants.KEY_RETURN, 0, 0);
        assertEquals(List.of("5", CONFIRM), ACTIONS);
    }

    @Test
    void theCrossCancelsAndTheTabsDoNothing() throws Exception {
        TextPromptScreen prompt = ready("Quantity", "5", 960, 540);
        ModalShell.Nav nav = ModalShell.of(960, 540).nav(UiFonts.select(minecraft.font)::width);
        for (Rect tab : nav.tabs()) {
            prompt.mouseClicked(tab.x() + 2, tab.y() + 2, 0);
        }
        prompt.mouseClicked(nav.settings().x() + 2, nav.settings().y() + 2, 0);
        assertEquals(List.of(), ACTIONS);
        prompt.mouseClicked(nav.close().x() + 2, nav.close().y() + 2, 0);
        assertEquals(List.of("close"), ACTIONS);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"Confirm, true", "Cancel, true", "cross, true", "Enter, false", "Escape, false"})
    void onlyAClickMakesTheNextMenuIgnoreItsSecondHalf(String how, boolean ignored) throws Exception {
        Util.timeSource = () -> 1_000_000_000L;
        TextPromptScreen prompt = ready("Quantity", "5", 480, 270);
        Rect cross = ModalShell.of(480, 270).closeArea(UiFonts.select(minecraft.font)::width);
        Rect area = switch (how) {
            case "Confirm", "Cancel" -> button(prompt, how);
            case "cross" -> cross;
            default -> button(prompt, "Confirm");
        };
        double x = area.x() + 3;
        double y = area.y() + 3;
        NativeMenuScreen.openingBy(new NativeMenuScreen.MousePress("Quantity", x, y, 1000));
        switch (how) {
            case "Enter" -> enter(prompt);
            case "Escape" -> prompt.keyPressed(InputConstants.KEY_ESCAPE, 0, 0);
            default -> {
                NativeMenuScreen.openingBy(null);
                prompt.mouseClicked(x, y, 0);
            }
        }
        assertFalse(ACTIONS.isEmpty());

        askedBy("Manage listing", steak(1));
        Method guard = NativeMenuScreen.class.getDeclaredMethod("finishesDoubleClick", double.class, double.class);
        guard.setAccessible(true);
        assertEquals(ignored, guard.invoke(minecraft.screen, x, y));
    }

    private static Rect button(TextPromptScreen prompt, String label) {
        return prompt.children().stream().filter(FlatButton.class::isInstance).map(FlatButton.class::cast)
                .filter(button -> button.getMessage().getString().equals(label))
                .map(button -> new Rect(button.getX(), button.getY(), button.getWidth(), button.getHeight()))
                .findFirst().orElseThrow();
    }

    private void askedBy(String title, ItemStack item) {
        shop.setItem(4, item);
        ChestMenu menu = new ChestMenu(MenuType.GENERIC_9x4, 7, inventory, shop, 4);
        minecraft.screen = new NativeMenuScreen(menu, Component.literal(title), MenuKind.detect(title, 4));
    }

    private TextPromptScreen ready(String title, String text, int width, int height) {
        TextPromptScreen prompt = new TextPromptScreen(anvil, Component.literal(title));
        prompt.init(minecraft, width, height);
        fill(text, named(Items.PAPER, text));
        prompt.tick();
        return prompt;
    }

    private void fill(String text, ItemStack result) {
        anvil.initializeContents(1, List.of(named(Items.PAPER, text), ItemStack.EMPTY, result), ItemStack.EMPTY);
    }

    private static ItemStack steak(int count) {
        ItemStack stack = named(Items.COOKED_BEEF, "Steak");
        stack.setCount(count);
        return stack;
    }

    private static ItemStack named(Item item, String name, String... lore) {
        ItemStack stack = new ItemStack(item);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        stack.set(DataComponents.LORE, new ItemLore(Stream.of(lore).<Component>map(Component::literal).toList()));
        return stack;
    }

    private static ViewCanvas draw(TextPromptScreen prompt) {
        ViewCanvas canvas = new ViewCanvas();
        prompt.render(canvas, -1, -1, 0);
        return canvas;
    }

    private static void type(TextPromptScreen prompt, String text) {
        text.chars().forEach(letter -> prompt.charTyped((char) letter, 0));
    }

    private static void enter(TextPromptScreen prompt) {
        prompt.keyPressed(InputConstants.KEY_RETURN, 0, 0);
        prompt.keyReleased(InputConstants.KEY_RETURN, 0, 0);
    }

    private static Rect box(TextPromptScreen prompt) throws ReflectiveOperationException {
        return (Rect) field(TextPromptScreen.class, "box").get(prompt);
    }

    private static EditBox input(TextPromptScreen prompt) throws ReflectiveOperationException {
        return (EditBox) field(TextPromptScreen.class, "input").get(prompt);
    }

    private static <T> T allocate(Class<T> type) throws ReflectiveOperationException {
        return type.cast(((Unsafe) field(Unsafe.class, "theUnsafe").get(null)).allocateInstance(type));
    }

    private static void set(Class<?> owner, Object target, String name, Object value) throws ReflectiveOperationException {
        field(owner, name).set(target, value);
    }

    private static Field field(Class<?> owner, String name) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static final class RecordingPlayer extends LocalPlayer {
        private RecordingPlayer() {
            super(null, null, null, null, null, false, false);
        }

        @Override
        public void closeContainer() {
            ACTIONS.add("close");
        }
    }

    private static final class RecordingGameMode extends MultiPlayerGameMode {
        private RecordingGameMode() {
            super(null, null);
        }

        @Override
        public void handleInventoryMouseClick(int containerId, int slot, int button, ClickType type, Player player) {
            ACTIONS.add("take " + slot);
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
            return true;
        }

        @Override
        public void send(Packet<?> packet) {
            ACTIONS.add(packet instanceof ServerboundRenameItemPacket rename ? rename.getName() : packet.toString());
        }
    }
}
