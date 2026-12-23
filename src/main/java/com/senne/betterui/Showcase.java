package com.senne.betterui;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;

import static net.minecraft.commands.Commands.literal;

/** Made-up players and chat messages that only this client sees, to look at every rank and cosmetic at once. */
@EventBusSubscriber(modid = "betterui", value = Dist.CLIENT)
public final class Showcase {
    private static final String OWNER = "<gradient:#F6A6D8:#8F7CFF>[Owner]</gradient> &f";
    private static final String ADMIN = "<gradient:#FF5A5F:#FF9A52>[Admin]</gradient> &f";
    private static final String MOD = "<gradient:#57C7FF:#7B7CFF>[Mod]</gradient> &f";
    private static final String INFERIUM = "<gradient:#54B77E:#9BE0B5>[Inferium]</gradient> &f";
    private static final String PRUDENTIUM = "<gradient:#5EDB55:#C7F55A>[Prudentium]</gradient> &f";
    private static final String TERTIUM = "<gradient:#E0B53B:#FFE06A>[Tertium]</gradient> &f";
    private static final String IMPERIUM = "<gradient:#4A8CFF:#7A5BFF>[Imperium]</gradient> &f";
    private static final String SUPREMIUM = "<gradient:#FF7A39:#FF4E86>[Supremium]</gradient> &f";
    private static final String INSANIUM = "<gradient:#FF4F93:#7E5CFF>[Insanium]</gradient> &f";

    private static final String ATM10 = "&8[ATM10] ";
    private static final String MONS = "&8[Mons] ";

    private static final String CHAMPION = "<gradient:#FFAA00:#FFFF55>Champion</gradient> ";
    private static final String MYTHIC = "<gradient:#FF5555:#FFAA00:#FFFF55>Mythic</gradient> ";
    private static final String CROWN = "&#FFD700♛ ";
    private static final String AURORA = "<gradient:#00C9FF:#92FE9D>Makena</gradient>";
    private static final String SUNSET = "<gradient:#FF5F6D:#FFC371>Efe</gradient>";

    private static final List<String> CHAT = List.of(
            "<" + OWNER + "Steve> Welcome! Only you can see these messages.",
            "<" + ADMIN + "Alex> The server restarts in ten minutes",
            "<" + MOD + "Noor> Please keep the chat friendly :pepeheart:",
            "<" + INFERIUM + "Sunny> Just joined, where do I start?",
            "<" + PRUDENTIUM + "Ari> Try the quest book first",
            "<" + TERTIUM + "Zuri> Selling spare essence at my shop",
            "<" + IMPERIUM + AURORA + "&f> My name has the Aurora gradient",
            "<" + MYTHIC + SUPREMIUM + "Kai> And I am wearing the Mythic title",
            "<" + CROWN + CHAMPION + INSANIUM + SUNSET + "&f> Badge, title and gradient at once",
            "<Olive> No rank yet, just a plain message",
            "&6[ATM10] &e★128 &b[Tertium] &fMilo&7: &fHello from All the Mods 10",
            "&6[Mons] &e★57 &b[Owner] &fRobin&7: &fHello from All the Mons\n&8  └─ &7Reactions: :catjam: 128",
            "&8  ┌─ &7Reply: &oWhere do I start?\n&9[Discord] &#FF55FFJamie&7: &fThe wiki has a good guide",
            "&9[Discord] &#55FFAACharlie&7: &fWe beat the final boss!\n&8  └─ &7Reactions: :pepeheart: 12, :catjam: 3, :tnt: 1");

    private static List<PlayerInfo> players = List.of();

    private Showcase() {
    }

    @SubscribeEvent
    static void onRegisterCommands(RegisterClientCommandsEvent event) {
        register(event.getDispatcher());
    }

    // "ui" itself has no action here, so /ui and /ui <tab> still go to the server.
    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(literal("ui").then(literal("showcase")
                .then(literal("tab")
                        .then(literal("on").executes(context -> showPlayers(context.getSource())))
                        .then(literal("off").executes(context -> hidePlayers(context.getSource()))))
                .then(literal("chat").executes(context -> printChat(context.getSource())))));
    }

    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        players = List.of();
    }

    /** The players of the tab list, followed by the showcase players while those are on. */
    public static List<PlayerInfo> withPlayers(List<PlayerInfo> online) {
        return players.isEmpty() ? online : Stream.concat(online.stream(), players.stream()).toList();
    }

    private static int showPlayers(CommandSourceStack source) {
        players = List.of(
                player("Steve", ATM10 + OWNER + "Steve", 1536),
                player("Robin", MONS + OWNER + "Robin", 1204),
                player("Alex", MONS + ADMIN + "Alex", 412),
                player("Noor", ATM10 + MOD + "Noor", 238),
                player("LongestNameEver_", ATM10 + INSANIUM + "LongestNameEver_", 873),
                player("Efe", MONS + CROWN + CHAMPION + INSANIUM + SUNSET, 2048),
                player("Kai", ATM10 + MYTHIC + SUPREMIUM + "Kai", 389),
                player("Makena", MONS + IMPERIUM + AURORA, 125),
                player("Milo", ATM10 + TERTIUM + "Milo", 96),
                player("Zuri", MONS + TERTIUM + "Zuri", 64),
                player("Ari", ATM10 + PRUDENTIUM + "Ari", 7),
                player("Nia", MONS + PRUDENTIUM + "Nia", 18),
                player("Sunny", ATM10 + INFERIUM + "Sunny", 0),
                player("Wren", ATM10 + CROWN + MYTHIC + "&fWren", 3),
                player("Olive", ATM10 + "&fOlive", 1),
                player("Juno", MONS + "&fJuno", 0));
        source.sendSuccess(() -> Component.literal("Showcase players are on. Only you can see them in the tab list."), false);
        return players.size();
    }

    private static int hidePlayers(CommandSourceStack source) {
        players = List.of();
        source.sendSuccess(() -> Component.literal("Showcase players are off."), false);
        return 1;
    }

    private static int printChat(CommandSourceStack source) {
        CHAT.forEach(line -> source.sendSuccess(() -> ColoredText.parse(line), false));
        return CHAT.size();
    }

    private static PlayerInfo player(String name, String line, int playtimeHours) {
        PlayerInfo player = new PlayerInfo(new GameProfile(UUIDUtil.createOfflinePlayerUUID(name), name), false);
        player.setTabListDisplayName(ColoredText.parse(line + "&7  " + playtimeHours + "h"));
        return player;
    }
}
