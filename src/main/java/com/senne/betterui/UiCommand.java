package com.senne.betterui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContextBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.CommandEvent;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

final class UiCommand {
    private static final int OVERVIEW_LIMITS = 3;
    private static final int TAB_LIMITS = 8;
    private static final int TOP_SIZE = 3;
    private static final Set<String> TODAY_COMMANDS = Set.of(Actions.Menu.TODAY.command(), Actions.Menu.DAILIES.command());
    // Today's own menu buttons run these commands too, and must not lead back to Today. Server thread only.
    private static boolean serverMenus;

    private UiCommand() {
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(literal("ui")
                .executes(context -> open(context.getSource().getPlayerOrException(), Tab.OVERVIEW))
                .then(literal(ModReminder.DISMISS)
                        .requires(source -> ServerSettings.current().downloadReminder())
                        .executes(context -> ModReminder.dismiss(
                                context.getSource().getPlayerOrException(), System.currentTimeMillis())))
                .then(argument("tab", StringArgumentType.word())
                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                Arrays.stream(Tab.values()).map(Tab::id), builder))
                        .executes(context -> open(context.getSource().getPlayerOrException(),
                                Tab.parse(StringArgumentType.getString(context, "tab"))))));
    }

    /** Shows Today instead of the menu of /today or /dailies when the player's client and the data allow it. */
    static void onCommand(CommandEvent event) {
        if (opensToday(event.getParseResults(), Bridge::snapshot)) {
            event.setCanceled(true);
        }
    }

    static boolean opensToday(ParseResults<CommandSourceStack> parsed, Function<ServerPlayer, JsonObject> snapshots) {
        ServerPlayer player = parsed.getContext().getSource().getPlayer();
        return !serverMenus && player != null && isTodayCommand(parsed) && Network.openToday(player, snapshots);
    }

    /** Runs an action of the UI, whose commands open the server menu that the player asked for. */
    static void withServerMenus(Runnable action) {
        serverMenus = true;
        try {
            action.run();
        } finally {
            serverMenus = false;
        }
    }

    // The parser leaves out commands that the player may not use, so those keep their own error.
    private static boolean isTodayCommand(ParseResults<CommandSourceStack> parsed) {
        CommandContextBuilder<CommandSourceStack> context = parsed.getContext();
        return !parsed.getReader().canRead() && context.getCommand() != null && context.getNodes().size() == 1
                && TODAY_COMMANDS.contains(context.getNodes().getFirst().getNode().getName());
    }

    private static int open(ServerPlayer player, Tab tab) {
        if (!Network.open(player, tab)) {
            summary(player, tab, Bridge.snapshot(player)).forEach(player::sendSystemMessage);
        }
        return 1;
    }

    private static List<Component> summary(ServerPlayer player, Tab tab, JsonObject snapshot) {
        List<Component> lines = new ArrayList<>();
        lines.add(navigation(tab));
        int header = lines.size();
        if (shows(tab, Tab.TODAY) && (snapshot.has("leveling") || snapshot.has("economy"))) {
            today(player, tab, snapshot.has("leveling") ? snapshot.getAsJsonObject("leveling") : new JsonObject(), lines);
        }
        if (shows(tab, Tab.EVENTS) && snapshot.has("events")) {
            events(player, tab, snapshot.getAsJsonObject("events"), lines);
        }
        if (shows(tab, Tab.PROGRESS) && snapshot.has("leveling")) {
            leveling(player, tab, snapshot.getAsJsonObject("leveling"), lines);
        }
        if (shows(tab, Tab.PROGRESS) && snapshot.has("economy")) {
            economy(player, tab, snapshot.getAsJsonObject("economy"), lines);
        }
        if (shows(tab, Tab.LIMITS) && snapshot.has("limits")) {
            limits(player, tab, snapshot.getAsJsonObject("limits"), lines);
        }
        if (shows(tab, Tab.LIMITS) && snapshot.has("rtp")) {
            rtp(player, snapshot.getAsJsonObject("rtp"), lines);
        }
        if (shows(tab, Tab.LAGWATCH) && snapshot.has("lagwatch")) {
            lagwatch(player, snapshot.getAsJsonObject("lagwatch"), lines);
        }
        if (lines.size() == header) {
            lines.add(Component.literal("Nothing available here on this server.").withStyle(ChatFormatting.GRAY));
        }
        return lines;
    }

    private static boolean shows(Tab selected, Tab section) {
        return selected == Tab.OVERVIEW || selected == section;
    }

    private static Component navigation(Tab selected) {
        MutableComponent line = Component.empty();
        for (Tab tab : Tab.values()) {
            line.append(tab == selected
                    ? Component.literal("[" + tab.label() + "] ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
                    : button(tab.label(), "/ui " + tab.id()));
        }
        return line;
    }

    private static void today(ServerPlayer player, Tab tab, JsonObject leveling, List<Component> lines) {
        List<JsonObject> challenges = HubData.objects(leveling, "challenges");
        List<JsonObject> regular = challenges.stream().filter(challenge -> !flag(challenge, "bonus")).toList();
        List<JsonObject> bonuses = challenges.stream().filter(challenge -> flag(challenge, "bonus")).toList();
        boolean bonusDone = bonuses.stream().anyMatch(UiCommand::done);
        List<String> parts = new ArrayList<>();
        if (leveling.has("claimed")) {
            parts.add(leveling.get("claimed").getAsBoolean() ? "login XP earned" : "login XP pending");
        }
        if (leveling.has("streak")) {
            parts.add(leveling.get("streak").getAsInt() + "-day streak");
        }
        if (leveling.has("dailyXp")) {
            boolean capped = leveling.has("dailyCap") && leveling.get("dailyCap").getAsDouble() > 0;
            parts.add(number(leveling.get("dailyXp")) + (capped ? "/" + number(leveling.get("dailyCap")) : "") + " XP");
        }
        if (!challenges.isEmpty()) {
            // Only one bonus choice can be completed a day, so all choices count as one challenge.
            long done = regular.stream().filter(UiCommand::done).count() + (bonusDone ? 1 : 0);
            parts.add(done + "/" + (regular.size() + (bonuses.isEmpty() ? 0 : 1)) + " challenges");
        }
        if (flag(leveling, "bonusPaid")) {
            parts.add("bonus earned");
        } else if (leveling.has("bonusXp")) {
            parts.add("bonus +" + number(leveling.get("bonusXp")) + " XP");
        }
        boolean overview = tab == Tab.OVERVIEW;
        if (overview && parts.isEmpty()) {
            return;
        }
        MutableComponent line = line("Today", parts.isEmpty() ? List.of("no daily progress") : parts);
        link(line, player, "Today", "/today");
        if (!overview) {
            link(line, player, "Dailies", "/dailies");
        }
        link(line, player, "Daily reward", "/daily");
        lines.add(line);
        if (!overview) {
            challenges.forEach(challenge -> lines.add(challenge(challenge, bonusDone)));
        }
    }

    private static Component challenge(JsonObject challenge, boolean bonusDone) {
        boolean bonus = flag(challenge, "bonus");
        boolean done = done(challenge);
        boolean closed = bonus && bonusDone && !done;
        String text = "  " + (bonus ? "Bonus: " : "") + challenge.get("title").getAsString() + ": "
                + (done ? "done" : closed ? "closed"
                        : number(challenge.get("progress")) + "/" + number(challenge.get("target")));
        if (!done && !closed && flag(challenge, "tracked")) {
            text += ", tracked";
        }
        return Component.literal(text).withStyle(done ? ChatFormatting.GREEN : ChatFormatting.GRAY);
    }

    private static boolean flag(JsonObject json, String key) {
        return json.has(key) && json.get(key).getAsBoolean();
    }

    private static boolean done(JsonObject challenge) {
        int target = challenge.get("target").getAsInt();
        return target > 0 && challenge.get("progress").getAsInt() >= target;
    }

    private static void events(ServerPlayer player, Tab tab, JsonObject events, List<Component> lines) {
        List<String> parts = new ArrayList<>();
        boolean running = events.has("title");
        parts.add(running ? events.get("title").getAsString() : "none running");
        if (events.has("remaining")) {
            parts.add(duration(events.get("remaining")) + " left");
        }
        if (events.has("score")) {
            parts.add(number(events.get("score")) + " points");
        }
        if (events.has("rank")) {
            parts.add("rank #" + events.get("rank").getAsInt());
        }
        if (events.has("next")) {
            parts.add("next in " + duration(events.get("next")));
        }
        MutableComponent line = line("Event", parts);
        link(line, player, "Status", "/event status");
        if (running) {
            link(line, player, "Submit", "/event submit");
        }
        lines.add(line);
        top(tab, events, lines);
    }

    private static void leveling(ServerPlayer player, Tab tab, JsonObject leveling, List<Component> lines) {
        List<String> parts = new ArrayList<>();
        if (leveling.has("level")) {
            parts.add("level " + leveling.get("level").getAsInt());
        }
        if (leveling.has("xp")) {
            parts.add(number(leveling.get("xp"))
                    + (leveling.has("needed") ? "/" + number(leveling.get("needed")) : "") + " XP");
        }
        MutableComponent line = line("Leveling", parts);
        link(line, player, "Level", "/level");
        link(line, player, "Dailies", "/dailies");
        lines.add(line);
        top(tab, leveling, lines);
    }

    private static void economy(ServerPlayer player, Tab tab, JsonObject economy, List<Component> lines) {
        MutableComponent line = line("Balance",
                economy.has("balance") ? List.of(economy.get("balance").getAsString()) : List.of());
        link(line, player, "Transactions", "/transactions");
        link(line, player, "Top", "/baltop");
        lines.add(line);
        top(tab, economy, lines);
    }

    private static void limits(ServerPlayer player, Tab tab, JsonObject limits, List<Component> lines) {
        List<JsonObject> groups = new ArrayList<>();
        if (limits.has("groups")) {
            limits.getAsJsonArray("groups").forEach(group -> groups.add(group.getAsJsonObject()));
        }
        groups.sort(Comparator.comparingDouble(UiCommand::fullness).reversed());
        int shown = Math.min(tab == Tab.LIMITS ? TAB_LIMITS : OVERVIEW_LIMITS, groups.size());
        MutableComponent line = line("Limits", groups.isEmpty() ? List.of("no limited blocks") : List.of());
        link(line, player, shown < groups.size() ? "All " + groups.size() : "Placed blocks", "/limits");
        lines.add(line);
        for (JsonObject group : groups.subList(0, shown)) {
            String text = "  " + group.get("name").getAsString() + ": " + usage(group, "count", "limit");
            if (group.has("teamCount")) {
                text += ", team " + usage(group, "teamCount", "teamLimit");
            }
            lines.add(Component.literal(text)
                    .withStyle(fullness(group) >= 1 ? ChatFormatting.RED : ChatFormatting.GRAY));
        }
    }

    private static void rtp(ServerPlayer player, JsonObject rtp, List<Component> lines) {
        boolean waiting = rtp.has("cooldown") && rtp.get("cooldown").getAsDouble() > 0;
        boolean random = rtp.has("dimensions") && !rtp.getAsJsonArray("dimensions").isEmpty();
        String status = waiting ? "ready in " + duration(rtp.get("cooldown"))
                : random ? "ready" : "random not available here";
        MutableComponent line = line("RTP", List.of(status));
        // Another mod can own /rtp; /betterrtp is always ours.
        link(line, player, "Destinations", "/betterrtp");
        if (!waiting && random) {
            link(line, player, "Random", "/betterrtp random");
        }
        lines.add(line);
    }

    private static void lagwatch(ServerPlayer player, JsonObject lagwatch, List<Component> lines) {
        List<String> parts = new ArrayList<>();
        if (lagwatch.has("tps")) {
            parts.add(number(lagwatch.get("tps")) + " TPS");
        }
        if (lagwatch.has("mspt")) {
            parts.add(number(lagwatch.get("mspt")) + " ms/tick");
        }
        if (lagwatch.has("summary")) {
            parts.add(lagwatch.get("summary").getAsString());
        }
        MutableComponent line = line("Server", parts);
        link(line, player, "Scan", "/lagwatch scan");
        if (lagwatch.has("url")) {
            String url = lagwatch.get("url").getAsString();
            line.append(button("Report", url, new ClickEvent(ClickEvent.Action.OPEN_URL, url)));
        }
        lines.add(line);
    }

    private static void top(Tab tab, JsonObject section, List<Component> lines) {
        if (tab == Tab.OVERVIEW || !section.has("top")) {
            return;
        }
        JsonArray top = section.getAsJsonArray("top");
        List<String> entries = new ArrayList<>();
        for (int i = 0; i < Math.min(TOP_SIZE, top.size()); i++) {
            JsonObject entry = top.get(i).getAsJsonObject();
            entries.add("#" + (i + 1) + " " + entry.get("name").getAsString() + " " + entry.get("value").getAsString());
        }
        if (!entries.isEmpty()) {
            lines.add(Component.literal("  Top: " + String.join(", ", entries)).withStyle(ChatFormatting.GRAY));
        }
    }

    private static MutableComponent line(String title, List<String> parts) {
        return Component.empty()
                .append(Component.literal(title + ": ").withStyle(ChatFormatting.AQUA))
                .append(Component.literal(parts.isEmpty() ? "" : String.join(", ", parts) + " "));
    }

    private static void link(MutableComponent line, ServerPlayer player, String label, String command) {
        CommandSourceStack source = player.createCommandSourceStack();
        ParseResults<CommandSourceStack> parsed =
                player.server.getCommands().getDispatcher().parse(command.substring(1), source);
        if (!parsed.getReader().canRead() && parsed.getContext().getLastChild().getCommand() != null) {
            line.append(button(label, command));
        }
    }

    private static Component button(String label, String command) {
        return button(label, command, new ClickEvent(ClickEvent.Action.RUN_COMMAND, command));
    }

    static Component button(String label, String hover, ClickEvent click) {
        return Component.literal("[" + label + "] ").withStyle(style -> style
                .withColor(ChatFormatting.GREEN)
                .withClickEvent(click)
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(hover))));
    }

    private static String usage(JsonObject group, String count, String limit) {
        String used = group.get(count).getAsString();
        return limited(group, limit) ? used + "/" + group.get(limit).getAsInt() : used;
    }

    private static double fullness(JsonObject group) {
        return Math.max(ratio(group, "count", "limit"), ratio(group, "teamCount", "teamLimit"));
    }

    private static double ratio(JsonObject group, String count, String limit) {
        if (!group.has(count) || !limited(group, limit)) {
            return 0;
        }
        int used = group.get(count).getAsInt();
        return used == 0 ? 0 : (double) used / group.get(limit).getAsInt();
    }

    // Better-Limits uses -1 for an unlimited cap and 0 for a forbidden block.
    private static boolean limited(JsonObject group, String limit) {
        return group.has(limit) && group.get(limit).getAsInt() >= 0;
    }

    private static String number(JsonElement value) {
        return new DecimalFormat("#,##0.#", DecimalFormatSymbols.getInstance(Locale.ROOT)).format(value.getAsDouble());
    }

    private static String duration(JsonElement seconds) {
        long total = Math.max(0, (long) Math.ceil(seconds.getAsDouble()));
        if (total >= 3600) {
            return total / 3600 + "h " + total % 3600 / 60 + "m";
        }
        return total >= 60 ? total / 60 + "m " + total % 60 + "s" : total + "s";
    }
}
