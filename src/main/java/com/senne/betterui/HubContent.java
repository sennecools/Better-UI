package com.senne.betterui;

import com.google.gson.JsonObject;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.RootCommandNode;
import java.util.List;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.jetbrains.annotations.Nullable;

final class HubContent {
    private static final int GAP = 6;
    private static final int PAD = 8;
    private static final int LINE = 11;
    private static final int BUTTON = 20;
    private static final int TOP_SIZE = 5;

    static final List<Actions.Menu> LEVELING_MENUS = List.of(
        Actions.Menu.LEVEL, Actions.Menu.TODAY, Actions.Menu.DAILIES, Actions.Menu.WARDROBE);
    static final List<Actions.Menu> ECONOMY_MENUS = List.of(
        Actions.Menu.SHOP, Actions.Menu.MY_SHOP, Actions.Menu.ECONOMY_HUB,
        Actions.Menu.DAILY_REWARD, Actions.Menu.INBOX, Actions.Menu.GAMES, Actions.Menu.COINFLIP);
    static final List<Actions.Menu> LIMITS_MENUS = List.of(Actions.Menu.BLOCK_LIMITS, Actions.Menu.RTP_PICKER);

    record Action(String label, boolean enabled, Runnable run) {
    }

    private HubContent() {
    }

    static int progress(BetterUiScreen s, JsonObject root, int width) {
        JsonObject leveling = HubData.section(root, "leveling");
        JsonObject economy = HubData.section(root, "economy");
        int y;
        if (leveling == null) {
            y = unavailable(s, "Leveling", 0, width);
        } else {
            int inner = width - PAD * 2;
            OptionalDouble level = HubData.number(leveling, "level");
            s.card(0, 0, width, 34);
            pair(s, level.isPresent() ? "Level " + HubData.amount(level.getAsDouble()) : "Level unknown",
                level.isPresent() ? UiPalette.TEXT : UiPalette.MUTED, xpLabel(leveling, " XP"), UiPalette.MUTED, PAD, PAD, inner);
            xpBar(s, leveling, PAD, 22, inner);
            y = 34 + GAP;
        }
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        RootCommandNode<?> commands = connection == null ? new RootCommandNode<>() : connection.getCommands().getRoot();
        y = buttons(s, heading(s, "Leveling menus", y, width), width, levelingLinks(s, leveling, commands));
        y = buttons(s, heading(s, "Economy menus", y, width), width, economyMenus(commands).stream().map(menu -> open(s, commands, menu)).toList());

        int w = columnWidth(width, 2);
        boolean stacked = w < 140;
        List<JsonObject> levels = HubData.objects(leveling, "top");
        List<JsonObject> coins = HubData.objects(economy, "top");
        int height = boardHeight(Math.max(levels.size(), coins.size()), stacked);
        board(s, "Top levels", leveling, levels, UiPalette.TEXT, 0, y, w, height, stacked);
        board(s, "Top coins", economy, coins, UiPalette.GOLD, w + GAP, y, w, height, stacked);
        return y + height;
    }

    // Coinflip is in the games lobby; an older server has no lobby and keeps the button.
    static List<Actions.Menu> economyMenus(RootCommandNode<?> commands) {
        Actions.Menu left = canOpen(commands, Actions.Menu.COINFLIP) && !canOpen(commands, Actions.Menu.GAMES)
            ? Actions.Menu.GAMES : Actions.Menu.COINFLIP;
        return ECONOMY_MENUS.stream().filter(menu -> menu != left).toList();
    }

    // The Today tab shows the challenges of both server menus, so it replaces them once the server sends any.
    private static List<Action> levelingLinks(BetterUiScreen s, @Nullable JsonObject leveling, RootCommandNode<?> commands) {
        boolean listed = HubData.objects(leveling, "challenges").stream().anyMatch(challenge -> !HubData.string(challenge, "title").isEmpty());
        if (!listed || !canOpen(commands, Actions.Menu.TODAY) && !canOpen(commands, Actions.Menu.DAILIES)) {
            return LEVELING_MENUS.stream().map(menu -> open(s, commands, menu)).toList();
        }
        return LEVELING_MENUS.stream().filter(menu -> menu != Actions.Menu.DAILIES)
            .map(menu -> menu == Actions.Menu.TODAY ? new Action(menu.label(), true, () -> s.select(Tab.TODAY)) : open(s, commands, menu))
            .toList();
    }

    private static Action open(BetterUiScreen s, RootCommandNode<?> commands, Actions.Menu menu) {
        return new Action(menu.label(), canOpen(commands, menu), opener(s, menu));
    }

    // The screen hands the click over to Daily Rewards, so its second half collects nothing there.
    static Runnable opener(BetterUiScreen s, Actions.Menu menu) {
        return menu == Actions.Menu.DAILY_REWARD ? () -> s.action("menu", menu.id()) : () -> Network.action("menu", menu.id());
    }

    // The server only sends commands this player may use, so a missing node means no mod or no permission.
    static boolean canOpen(RootCommandNode<?> commands, Actions.Menu menu) {
        CommandNode<?> node = commands.getChild(menu.command());
        return node != null && node.getCommand() != null;
    }

    static Action submitItem(@Nullable JsonObject events) {
        String canSubmit = HubData.string(events, "canSubmit");
        // An older server sends no canSubmit, so any live event then counts.
        boolean enabled = canSubmit.isEmpty() ? !HubData.string(events, "title").isEmpty() : canSubmit.equals("true");
        return new Action("Submit Event Item", enabled, () -> Network.action("event_submit", ""));
    }

    static Action toggleBossBar(@Nullable JsonObject events) {
        return new Action(toggleLabel("Event BossBar", events, "bossbar"), events != null, () -> Network.action("event_toggle_bossbar", ""));
    }

    static Action scanBase(@Nullable JsonObject lagWatch) {
        return new Action("Scan My Base", lagWatch != null, () -> Network.action("lagwatch_scan", ""));
    }

    static Action toggleOverlay(@Nullable JsonObject lagWatch) {
        return new Action(toggleLabel("3D Lag Overlay", lagWatch, "overlay"), lagWatch != null, () -> Network.action("lagwatch_overlay_toggle", ""));
    }

    // A server that cannot report the state sends none, so the label then claims neither.
    private static String toggleLabel(String name, @Nullable JsonObject section, String key) {
        return switch (HubData.string(section, key)) {
            case "true" -> name + " [ON]";
            case "false" -> name + " [OFF]";
            default -> name;
        };
    }

    private static int buttons(BetterUiScreen s, int y, int width, List<Action> actions) {
        int widest = actions.stream().mapToInt(action -> s.font().width(action.label())).max().orElse(0) + PAD * 2;
        int columns = Math.clamp((width + GAP) / (widest + GAP), 1, Math.min(4, actions.size()));
        if (columns == 3 && actions.size() == 4) {
            columns = 2;
        }
        int w = columnWidth(width, columns);
        for (int i = 0; i < actions.size(); i++) {
            Action action = actions.get(i);
            s.button(action.label(), i % columns * (w + GAP), y + i / columns * (BUTTON + GAP), w,
                action.enabled(), action.run());
        }
        return y + (actions.size() + columns - 1) / columns * (BUTTON + GAP);
    }

    private static int boardHeight(int entries, boolean stacked) {
        int rows = Math.clamp(entries, 1, TOP_SIZE);
        return PAD * 2 + 14 + rows * (stacked ? LINE * 2 + 2 : LINE + 1) - 3;
    }

    private static void board(BetterUiScreen s, String title, @Nullable JsonObject section, List<JsonObject> top,
                              int valueColor, int x, int y, int w, int height, boolean stacked) {
        int left = x + PAD;
        int inner = w - PAD * 2;
        s.card(x, y, w, height);
        s.text(title, left, y + PAD, inner, UiPalette.MUTED);
        int rowY = y + PAD + 14;
        if (top.isEmpty()) {
            s.text(section == null ? "Unavailable" : "No entries yet", left, rowY, inner, UiPalette.MUTED);
            return;
        }
        for (int i = 0; i < Math.min(top.size(), TOP_SIZE); i++) {
            String name = HubData.string(top.get(i), "name");
            String value = HubData.string(top.get(i), "value");
            s.text(Integer.toString(i + 1), left, rowY, 10, i == 0 ? UiPalette.TEXT : UiPalette.MUTED);
            if (stacked) {
                s.text(name, left + 12, rowY, inner - 12, UiPalette.TEXT);
                s.text(value, left + 12, rowY + LINE, inner - 12, valueColor);
                rowY += LINE * 2 + 2;
            } else {
                pair(s, name, UiPalette.TEXT, value, valueColor, left + 12, rowY, inner - 12);
                rowY += LINE + 1;
            }
        }
    }

    private static int heading(BetterUiScreen s, String label, int y, int width) {
        s.text(label, 0, y + 2, width, UiPalette.MUTED);
        return y + 15;
    }

    private static int unavailable(BetterUiScreen s, String title, int y, int width) {
        int height = PAD * 2 + LINE * 2 - 2;
        s.card(0, y, width, height);
        s.text(title, PAD, y + PAD, width - PAD * 2, UiPalette.TEXT);
        s.text("Not available on this server", PAD, y + PAD + LINE, width - PAD * 2, UiPalette.MUTED);
        return y + height + GAP;
    }

    static void pair(BetterUiScreen s, String left, int leftColor, String right, int rightColor, int x, int y, int w) {
        int room = left.isEmpty() ? w : Math.max(w / 2, w - s.font().width(left) - GAP);
        int rightWidth = Math.min(s.font().width(right), room);
        if (!left.isEmpty()) {
            s.text(left, x, y, right.isEmpty() ? w : w - rightWidth - GAP, leftColor);
        }
        if (!right.isEmpty()) {
            s.text(right, x + w - rightWidth, y, rightWidth, rightColor);
        }
    }

    static String eventTime(@Nullable JsonObject events) {
        boolean active = !HubData.string(events, "title").isEmpty();
        OptionalDouble seconds = HubData.number(events, active ? "remaining" : "next");
        if (seconds.isEmpty()) {
            return "";
        }
        String time = HubData.duration(seconds.getAsDouble());
        return active ? time + " left" : "Next in " + time;
    }

    static String xpLabel(@Nullable JsonObject leveling, String unit) {
        OptionalDouble xp = HubData.number(leveling, "xp");
        double needed = HubData.number(leveling, "needed").orElse(0);
        if (xp.isEmpty()) {
            return "";
        }
        return needed > 0 ? HubData.amount(xp.getAsDouble()) + "/" + HubData.amount(needed) + unit : "Max level";
    }

    private static void xpBar(BetterUiScreen s, @Nullable JsonObject leveling, int x, int y, int w) {
        double needed = HubData.number(leveling, "needed").orElse(0);
        OptionalDouble xp = HubData.number(leveling, "xp");
        if (xp.isPresent()) {
            s.bar(x, y, w, needed > 0 ? xp.getAsDouble() / needed : 1, UiPalette.CYAN);
        }
    }

    static int tpsColor(double tps) {
        return tps >= 18 ? UiPalette.TEXT : tps >= 15 ? UiPalette.MUTED : UiPalette.RED;
    }

    static int msptColor(double mspt) {
        return mspt > 50 ? UiPalette.RED : mspt >= 40 ? UiPalette.MUTED : UiPalette.TEXT;
    }

    static int usageColor(double fraction) {
        return fraction >= 1 ? UiPalette.RED : UiPalette.CYAN;
    }

    private static int columnWidth(int width, int columns) {
        return (width - GAP * (columns - 1)) / columns;
    }
}
