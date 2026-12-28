package com.senne.betterui;

import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;
import org.slf4j.Logger;

final class Actions {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String EVENTS = "betterevents";
    private static final String RTP = "betterrtp";
    private static final String LAGWATCH = "betterlagwatch";
    private static final String ECONOMY = "simpleeconomy";
    private static final String LEVELING = "betterleveling";
    private static final String LIMITS = "betterlimits";
    private static final String INVALID = "That request is not valid.";
    // Eight digits cover every world coordinate and always fit an int.
    private static final Pattern SPOT =
            Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+ -?\\d{1,8} -?\\d{1,8} -?\\d{1,8}");
    private static final Pattern NOTICE = Pattern.compile("(\\S+) (on|off)");

    enum Menu {
        SHOP("Shop", ECONOMY, "shops"),
        MY_SHOP("My Shop", ECONOMY, "shop"),
        ECONOMY_HUB("Economy Menu", ECONOMY, "economy"),
        INBOX("Inbox", ECONOMY, "inbox"),
        DAILY_REWARD("Daily Reward", ECONOMY, "daily"),
        GAMES("Games", ECONOMY, "games"),
        COINFLIP("Coinflip", ECONOMY, "coinflip"),
        LEVEL("Leveling", LEVELING, "level"),
        TODAY("Today", LEVELING, "today"),
        DAILIES("Dailies", LEVELING, "dailies"),
        WARDROBE("Wardrobe", LEVELING, "wardrobe"),
        // Another mod can own /rtp; /betterrtp is always ours.
        RTP_PICKER("RTP Picker", RTP, "betterrtp"),
        BLOCK_LIMITS("Block Limits", LIMITS, "limits");

        private final String id = name().toLowerCase(Locale.ROOT);
        private final String label;
        private final String mod;
        private final String command;

        Menu(String label, String mod, String command) {
            this.label = label;
            this.mod = mod;
            this.command = command;
        }

        String id() {
            return id;
        }

        String label() {
            return label;
        }

        String mod() {
            return mod;
        }

        String command() {
            return command;
        }

        static Optional<Menu> find(String id) {
            return Arrays.stream(values()).filter(menu -> menu.id.equals(id)).findFirst();
        }
    }

    private Actions() {
    }

    static void run(ServerPlayer player, String action, String arg) {
        switch (action) {
            case "menu" -> Menu.find(arg).ifPresentOrElse(menu -> command(player, menu.mod(), menu.command()),
                    () -> LOGGER.debug("Ignored unknown Better-UI menu from {}", player.getUUID()));
            case "event_submit" -> command(player, EVENTS, "event submit");
            case "event_answer" -> attempt(player, EVENTS, () -> EventData.answer(player, arg));
            case "event_toggle_bossbar" -> toggle(player, EVENTS, Actions::eventDisplayHidden, "event show", "event hide");
            case "rtp" -> rtp(player, arg);
            case "lagwatch_scan" -> command(player, LAGWATCH, "lagwatch scan");
            case "lagwatch_overlay_toggle" ->
                    toggle(player, LAGWATCH, Actions::overlayOff, "lagwatch overlay on", "lagwatch overlay off");
            case "lagwatch_highlight" -> lagwatchHighlight(player, arg);
            case "limits_highlight" -> attempt(player, LIMITS, () -> LimitsData.highlight(player, arg));
            // Better-Leveling grants its login XP on join; the reward a player claims is the SimpleEconomy one.
            case "today_claim" -> command(player, Menu.DAILY_REWARD.mod(), Menu.DAILY_REWARD.command());
            case "today_track" -> attempt(player, LEVELING, () -> DailyActions.track(player, arg));
            case "today_reroll" -> attempt(player, LEVELING, () -> DailyActions.reroll(player, arg));
            case "notice" -> notice(player, arg, Notices::kinds);
            case "notices_quiet" -> noticesQuiet(player, arg);
            default -> LOGGER.debug("Ignored unknown Better-UI action from {}", player.getUUID());
        }
    }

    private static void rtp(ServerPlayer player, String arg) {
        ResourceLocation requested = ResourceLocation.tryParse(arg);
        // Better-RTP has no dimension argument: it always searches the dimension the player is in.
        if (requested == null || !requested.equals(player.serverLevel().dimension().location())) {
            fail(player, "Random teleport only works in the dimension you are in.");
            return;
        }
        if (installed(player, RTP)) {
            command(player, RTP, randomCommand(asked -> isRandomFree(RtpData.read(asked)), player));
        }
    }

    /** The price can change after the player saw it, so anything not known to be free opens the menu that shows it. */
    static String randomCommand(State free, ServerPlayer player) {
        try {
            if (free.test(player)) {
                return "betterrtp random";
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            LOGGER.warn("Could not confirm the random teleport price of {}", RTP, unavailable);
        }
        return Menu.RTP_PICKER.command();
    }

    static boolean isRandomFree(JsonObject rtp) {
        return HubExtras.whole(HubData.section(rtp, "randomPrice"), "amount").orElse(-1) == 0;
    }

    private static void lagwatchHighlight(ServerPlayer player, String arg) {
        if (!isSpot(arg)) {
            fail(player, INVALID);
            return;
        }
        // The command itself only accepts spots from the latest report that this player may see.
        command(player, LAGWATCH, "lagwatch highlight " + arg);
    }

    /** Exactly "dimension x y z" with a namespaced dimension. */
    static boolean isSpot(String arg) {
        return SPOT.matcher(arg).matches();
    }

    /** Takes exactly "kind on" or "kind off", and only for a kind that this server can send. */
    static void notice(ServerPlayer player, String arg, Function<ServerPlayer, Map<String, Boolean>> kinds) {
        Matcher choice = NOTICE.matcher(arg);
        if (choice.matches() && kinds.apply(player).containsKey(choice.group(1))) {
            Notices.set(player, choice.group(1), choice.group(2).equals("on"));
        } else {
            LOGGER.debug("Ignored an unknown notice choice from {}", player.getUUID());
        }
    }

    private static void noticesQuiet(ServerPlayer player, String arg) {
        switch (arg) {
            case "on" -> Notices.setQuiet(player, true);
            case "off" -> Notices.setQuiet(player, false);
            default -> LOGGER.debug("Ignored an unknown quiet mode from {}", player.getUUID());
        }
    }

    private static void attempt(ServerPlayer player, String mod, Step step) {
        if (!installed(player, mod)) {
            return;
        }
        try {
            step.run();
        } catch (IllegalArgumentException invalid) {
            LOGGER.warn("Rejected a Better-UI request for {} from {}: {}", mod, player.getUUID(), invalid.getMessage());
            fail(player, INVALID);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError incompatible) {
            LOGGER.error("Could not run a Better-UI action with {}", mod, incompatible);
            fail(player, "This action does not support the installed " + mod + " version.");
        }
    }

    private static void toggle(ServerPlayer player, String mod, State off, String on, String turnOff) {
        if (!installed(player, mod)) {
            return;
        }
        boolean isOff;
        try {
            isOff = off.test(player);
        } catch (ReflectiveOperationException | RuntimeException incompatible) {
            LOGGER.error("Could not read the display state of {}", mod, incompatible);
            fail(player, "This toggle does not support the installed " + mod + " version. Use /" + on + " or /" + turnOff + ".");
            return;
        }
        command(player, mod, isOff ? on : turnOff);
    }

    // Only for constant commands or a validated spot; the player's own source keeps every permission check.
    private static void command(ServerPlayer player, String mod, String command) {
        if (installed(player, mod)) {
            player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack(), command);
        }
    }

    private static boolean installed(ServerPlayer player, String mod) {
        if (ModList.get().isLoaded(mod)) {
            return true;
        }
        fail(player, "This server does not have " + mod + " installed.");
        return false;
    }

    private static void fail(ServerPlayer player, String reason) {
        player.sendSystemMessage(Component.literal(reason).withStyle(ChatFormatting.RED));
    }

    static boolean eventDisplayHidden(ServerPlayer player) throws ReflectiveOperationException {
        return eventDisplayHidden(player, Notices.kinds(player));
    }

    static boolean eventDisplayHidden(ServerPlayer player, Map<String, Boolean> kinds) throws ReflectiveOperationException {
        Boolean bar = kinds.get(NoticeKind.EVENT_BAR.id());
        if (bar != null) {
            return !bar;
        }
        // Better-Events before 1.2.0 has no notice kinds and keeps this choice itself.
        Object controller = Class.forName("com.betterevents.BetterEvents").getMethod("controller").invoke(null);
        // Without a controller the command itself reports that events are not ready.
        if (controller == null) {
            return false;
        }
        Object presentation = read(read(controller, "host"), "presentation");
        return ((Set<?>) read(presentation, "hidden")).contains(player.getUUID());
    }

    static boolean overlayOff(ServerPlayer player) throws ReflectiveOperationException {
        Field off = Class.forName("com.betterlagwatch.commands.Overlay").getDeclaredField("OFF");
        off.setAccessible(true);
        return ((Set<?>) off.get(null)).contains(player.getUUID());
    }

    private static Object read(Object owner, String name) throws ReflectiveOperationException {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }

    @FunctionalInterface
    interface State {
        boolean test(ServerPlayer player) throws ReflectiveOperationException;
    }

    @FunctionalInterface
    private interface Step {
        void run() throws ReflectiveOperationException;
    }
}
