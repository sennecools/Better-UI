package com.senne.betterui;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Path;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.apache.maven.artifact.versioning.ArtifactVersion;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import static net.minecraft.commands.Commands.literal;

/** Finds a newer version of this mod on GitHub, tells the player, and installs it when the player asks for it. */
@EventBusSubscriber(modid = "betterui", value = Dist.CLIENT)
final class Updates {
    static final String COMMAND = "update";
    private static final String KEY = "update.betterui.";
    private static final Logger LOGGER = LogUtils.getLogger();
    // Ten seconds, so that the message stays below the messages that a server sends on joining.
    private static final int CHAT_DELAY_TICKS = 10 * 20;
    // The message is not urgent, so a slow server gets half a minute to say whether the player wants it.
    static final int ANSWER_TICKS = 30 * 20;
    private static final ChatGate CHAT_GATE = new ChatGate();
    private static final Status NOT_STARTED = new Status(Phase.NOT_STARTED, 0, Component.empty());
    // Not the lock of the memory itself, so that a slow disk never holds up a button.
    private static final Object SAVING = new Object();
    private static final Object HELPER = new Object();

    @Nullable
    private static volatile ModVersion running;
    @Nullable
    private static volatile UpdateInstaller installer;
    // A version that did not start here or needs another NeoForge, so nothing offers it.
    @Nullable
    private static volatile ModVersion withheld;
    private static volatile boolean prepared;
    private static volatile UpdateMemory memory = UpdateMemory.EMPTY;
    private static volatile Status status = NOT_STARTED;
    private static boolean joined;
    private static boolean toldInChat;
    private static boolean askedForServer;
    private static boolean readyHidden;
    private static boolean reached;
    private static boolean joinedAnyway;

    enum Phase {
        NOT_STARTED, WORKING, READY, FAILED
    }

    record Status(Phase phase, float progress, Component text) {
    }

    /** Holds the chat message back while the player turned it off on this server; one that cannot answer never does. */
    static final class ChatGate {
        private int waited;

        void reset() {
            waited = 0;
        }

        boolean isOpen(@Nullable NoticeState notices, BooleanSupplier ask) {
            if (notices != null) {
                return notices.on(NoticeKind.UI_UPDATES);
            }
            if (waited == 0 && !ask.getAsBoolean()) {
                return true;
            }
            return ++waited > ANSWER_TICKS;
        }
    }

    private Updates() {
    }

    static Component text(String key, Object... args) {
        return Component.translatable(KEY + key, args);
    }

    @SubscribeEvent
    static void onClientSetup(FMLClientSetupEvent event) {
        inBackground(() -> {
            ModList mods = ModList.get();
            running = ModVersion.parse(BetterUi.version());
            if (running == null) {
                return;
            }
            memory = UpdateMemory.load(memoryFile());
            Function<String, @Nullable ArtifactVersion> versions =
                    id -> mods.getModContainerById(id).map(mod -> mod.getModInfo().getVersion()).orElse(null);
            Path jar = mods.getModFileById(BetterUi.MOD_ID).getFile().getFilePath();
            installer = UpdateInstaller.of(FMLPaths.MODSDIR.get(), jar, running, versions);
            withholdUnusable(memory.latest());
            prepared = true;
            check(false);
        });
    }

    private static void withholdUnusable(@Nullable ModVersion latest) {
        UpdateInstaller target = installer;
        try {
            withheld = target != null && latest != null && !target.mayOffer(latest) ? latest : null;
        } catch (IOException unreadable) {
            LOGGER.debug("Could not read which versions do not work here", unreadable);
        }
    }

    // Not earlier, so that a version that cannot start leaves the previous jar and the updater alone.
    private static void onStarted() {
        UpdateInstaller target = installer;
        if (target == null) {
            return;
        }
        try {
            target.pass();
        } catch (IOException unwritable) {
            LOGGER.warn("Could not note that this version works", unwritable);
        }
        applySetting();
    }

    /**
     * Screens that only a game that works can show. A launcher can go straight to a server, which may be down. Any other
     * screen can be the list of loading errors.
     */
    static boolean provesStart(@Nullable Screen screen) {
        return screen instanceof TitleScreen || screen instanceof JoinMultiplayerScreen || screen instanceof ConnectScreen
                || screen instanceof DisconnectedScreen || screen instanceof UpdateJoinScreen;
    }

    /** Adds or removes the updater in the mods folder, as the player set it. */
    static void onSettingChanged() {
        if (reached) {
            inBackground(Updates::applySetting);
        }
    }

    // One at a time and with the setting of that moment, so the last change wins.
    private static void applySetting() {
        UpdateInstaller target = installer;
        synchronized (HELPER) {
            if (target != null) {
                UpdateHelper.set(FMLPaths.MODSDIR.get(), ChatConfig.autoUpdate());
            }
        }
    }

    private static void inBackground(Runnable work) {
        Thread.ofVirtual().name("betterui-update").start(work);
    }

    private static Path memoryFile() {
        return FMLPaths.GAMEDIR.get().resolve("betterui").resolve("update-check.json");
    }

    // The attempt counts as well, so that a game without a connection does not ask again at every start.
    private static void check(boolean now) {
        long time = System.currentTimeMillis();
        if (!ChatConfig.updateCheck() || !claimCheck(time, now)) {
            return;
        }
        save();
        try {
            found(new GitHubReleases().latest().version());
        } catch (IOException | RuntimeException failed) {
            LOGGER.debug("Could not look for a new version", failed);
        }
    }

    private static synchronized boolean claimCheck(long time, boolean now) {
        if (!now && !memory.mayCheck(time)) {
            return false;
        }
        memory = memory.checked(time);
        return true;
    }

    /** For a game that was already open when a release came out. */
    private static void lookAgain() {
        if (prepared && ChatConfig.updateCheck() && memory.mayCheck(System.currentTimeMillis())) {
            inBackground(() -> check(false));
        }
    }

    @SubscribeEvent
    static void onScreenInit(ScreenEvent.Init.Post event) {
        if (event.getScreen() instanceof JoinMultiplayerScreen) {
            lookAgain();
        }
    }

    private static void found(ModVersion latest) {
        // First, so that it is not on screen for a moment.
        withholdUnusable(latest);
        remember(known -> known.found(latest));
    }

    private static void remember(UnaryOperator<UpdateMemory> change) {
        change(change);
        save();
    }

    private static synchronized void change(UnaryOperator<UpdateMemory> change) {
        memory = change.apply(memory);
    }

    private static void save() {
        synchronized (SAVING) {
            memory.save(memoryFile());
        }
    }

    /** A server with a newer version is a reason to look at GitHub now, once per game; it decides nothing else. */
    static void onServerVersion(String text) {
        ModVersion server = ModVersion.parse(text);
        ModVersion own = running;
        ModVersion latest = memory.latest();
        if (askedForServer || server == null || own == null || !server.isNewerThan(own)
                || latest != null && !server.isNewerThan(latest)) {
            return;
        }
        askedForServer = true;
        inBackground(() -> check(true));
    }

    /** The newest known version when it is newer than this one. */
    @Nullable
    static ModVersion newest() {
        ModVersion latest = memory.latest();
        ModVersion own = running;
        return latest != null && own != null && latest.isNewerThan(own) ? latest : null;
    }

    /** The version to tell the player about, or null when there is none or it may wait. */
    @Nullable
    static ModVersion offer() {
        ModVersion newest = newest();
        boolean open = status.phase() == Phase.NOT_STARTED || status.phase() == Phase.FAILED;
        return ChatConfig.updateCheck() && open && newest != null && !newest.equals(withheld)
                && !memory.isPostponed(newest, System.currentTimeMillis()) ? newest : null;
    }

    /** Whether to ask now. Joining also looks for a newer version, but never waits for the answer. */
    static boolean asksBeforeJoin() {
        lookAgain();
        return !joinedAnyway && canInstall() && offer() != null;
    }

    /** The question takes the place of the message in chat. */
    static void askedBeforeJoin() {
        toldInChat = true;
    }

    static void joinAnyway() {
        joinedAnyway = true;
    }

    /** The screens about updates, which get the scale and the look of our menus. */
    static boolean isOurs(@Nullable Screen screen) {
        return screen instanceof UpdateScreen || screen instanceof UpdateJoinScreen;
    }

    static boolean showsOnTitle() {
        return isReady() ? !readyHidden : !joined && offer() != null;
    }

    static boolean isReady() {
        return status.phase() == Phase.READY;
    }

    static boolean canInstall() {
        return installer != null;
    }

    static Status status() {
        return status;
    }

    /** Hides the message that is on screen now: a new version for a day, a finished update until the next start. */
    static void later() {
        ModVersion latest = memory.latest();
        if (isReady()) {
            readyHidden = true;
        } else if (latest != null) {
            change(known -> known.postpone(latest, System.currentTimeMillis()));
            inBackground(Updates::save);
        }
    }

    static void forgetFailure() {
        if (status.phase() == Phase.FAILED) {
            status = NOT_STARTED;
        }
    }

    /** Downloads and installs the newest version. Only a button in our own screens may call this. */
    static void start() {
        UpdateInstaller target = installer;
        if (target == null || status.phase() == Phase.WORKING || isReady()) {
            return;
        }
        status = new Status(Phase.WORKING, 0, text("downloading"));
        inBackground(() -> {
            status = update(target);
            Minecraft.getInstance().execute(Updates::tellResult);
        });
    }

    private static Status update(UpdateInstaller target) {
        try {
            GitHubReleases github = new GitHubReleases();
            Release release = github.latest();
            found(release.version());
            if (!release.version().isNewerThan(running)) {
                return new Status(Phase.FAILED, 0, text("up_to_date"));
            }
            Component text = text("downloading_version", release.version().toString());
            byte[] file = github.download(release, received ->
                    status = new Status(Phase.WORKING, Math.min(1, (float) received / release.size()), text));
            target.install(release, file);
            target.deleteOlder();
            LOGGER.info("Installed {}, it runs after a restart", release.fileName());
            return new Status(Phase.READY, 1, text("ready"));
        } catch (UpdateInstaller.UnsupportedGameException unsupported) {
            withholdUnusable(memory.latest());
            return new Status(Phase.FAILED, 0, text("unsupported"));
        } catch (IOException | RuntimeException failed) {
            LOGGER.warn("Could not update Better-UI", failed);
            return new Status(Phase.FAILED, 0, text("failed"));
        }
    }

    private static void tellResult() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null && !(minecraft.screen instanceof UpdateScreen)) {
            minecraft.player.displayClientMessage(status.text().copy().withStyle(ChatFormatting.AQUA), false);
        }
    }

    @SubscribeEvent
    static void onLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
        joined = true;
        CHAT_GATE.reset();
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!reached && prepared && minecraft.getOverlay() == null && (minecraft.player != null || provesStart(minecraft.screen))) {
            reached = true;
            inBackground(Updates::onStarted);
        }
        if (toldInChat || minecraft.player == null || minecraft.player.tickCount < CHAT_DELAY_TICKS) {
            return;
        }
        ModVersion offer = offer();
        // Asks only when there is something to tell, so most logins cost the server nothing.
        if (offer != null && CHAT_GATE.isOpen(ClientUi.notices(), () -> Network.request(Tab.OVERVIEW))) {
            toldInChat = true;
            minecraft.player.displayClientMessage(chatMessage(offer, canInstall()), false);
        }
    }

    // A server can imitate this message, so its button only opens our own screen or the fixed download page.
    static Component chatMessage(ModVersion version, boolean canInstall) {
        Component button = canInstall
                ? UiCommand.button(text("update").getString(), text("update.description").getString(),
                        new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/ui " + COMMAND))
                : UiCommand.button(text("download").getString(), GitHubReleases.PAGE,
                        new ClickEvent(ClickEvent.Action.OPEN_URL, GitHubReleases.PAGE));
        return Component.empty()
                .append(text("available", version.toString()).copy().withStyle(ChatFormatting.AQUA))
                .append(" ")
                .append(button);
    }

    // Opens a tick later, because the chat closes itself after a typed command.
    @SubscribeEvent
    static void onRegisterCommands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(literal("ui").then(literal(COMMAND).executes(context -> {
            Minecraft minecraft = Minecraft.getInstance();
            minecraft.tell(() -> minecraft.setScreen(new UpdateScreen(null)));
            return 1;
        })));
    }
}
