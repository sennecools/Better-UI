package com.senne.betterui;

import java.util.HashMap;
import java.util.Map;
import java.util.function.IntFunction;

public enum MenuKind {
    SHOP,
    ECONOMY,
    LEVELING,
    RTP,
    LIMITS,
    DAILY,
    GENERIC;

    public enum Role {
        CARD,
        SIDEBAR,
        CONTROL,
        HIDDEN
    }

    private static final int COLUMNS = 9;
    private static final String CARDS = "CCCCCCCCC";
    private static final Map<Key, View> VIEWS = new HashMap<>();

    // One character per slot: C card, S sidebar, K control, . decoration. Titles are the literal server titles.
    static {
        view(SHOP, "Marketplace", CARDS, CARDS, CARDS, CARDS, "SSSSSSSSS", "KKS.S.S.K");
        view(SHOP, "Choose a variant", CARDS, CARDS, CARDS, CARDS, ".........", "KK..S...K");
        view(SHOP, "Shops", CARDS, CARDS, CARDS, CARDS, CARDS, "K...K...K");
        view(SHOP, "Categories", CARDS, "CC..C....", "....K....");
        view(SHOP, "Listing", "....C....", ".CCCC....", "CCCCCC...", "K..SS...S");
        view(SHOP, "Buy orders", CARDS, CARDS, CARDS, CARDS, CARDS, "K.S.K.K.K");
        view(SHOP, "New buy order", "....C....", ".CCC.C...", "C.C...C..", "K...K....");
        view(SHOP, "Sell to buy order", "....C....", ".CCCCC...", "....K....");
        view(SHOP, "My shop", CARDS, CARDS, CARDS, CARDS, "....S....", "KKKK.SSSK");
        view(SHOP, "Manage listing", "....C....", ".CCCCC.C.", "CCCCCC.C.", "K...K..K.");
        view(SHOP, "Sell an item", "....C....", ".CCCCC...", "C.C...C..", "K...K....");
        view(SHOP, "Sell an item", "....C....", ".CC.C.CC.", "..C.C.C..", ".CC.C.CCC", "....C....", "K...K....");
        view(SHOP, "Admin shops", CARDS, CARDS, CARDS, CARDS, CARDS, "K...K.K.K");
        view(SHOP, "Admin shop", CARDS, CARDS, CARDS, CARDS, CARDS, "K.K.K.S.K");
        view(SHOP, "New admin listing", "....C....", ".........", ".C.CCC.C.", "....C....", "K...K....");
        view(SHOP, "Edit admin listing", "....C....", ".........", ".C.CCC.C.", "....C....", "K...K...K");
        for (String title : new String[]{"Confirm purchase", "Confirm sale", "Remove listing?", "Feature listing?",
                "Buy a slot?", "Cancel buy order?", "Accept request?"}) {
            view(SHOP, title, ".........", "..K.C.K..", ".........");
        }
        view(SHOP, "Trade", "SC.....CS", "CCCSSSCCC", "CCCSSSCCC", "CCCSSSCCC", ".........", "...KKK...");
        view(SHOP, "Confirm trade", "SC.....CS", "CCCSSSCCC", "CCCSSSCCC", "CCCSSSCCC", ".........", "K...KK...");

        view(ECONOMY, "Economy Menu", "....S....", ".CCCCC.C.", "....K....");
        view(ECONOMY, "Inbox", CARDS, CARDS, CARDS, CARDS, CARDS, "KS..K.K.K");
        view(ECONOMY, "Coinflip Lobby", CARDS, CARDS, CARDS, CARDS, CARDS, "K..KKK..K");
        view(ECONOMY, "New Coinflip", "....S....", ".C.CCCCC.", "K...K....");
        view(ECONOMY, "Accept Coinflip?", ".........", "..K.C.K..", ".........");
        view(ECONOMY, "Coinflip", "..C...C..", "..C.C.C..", "..C.K.C..");
        view(ECONOMY, "Games", "....S....", ".........", "..C.C.C..", ".........", ".........", "K.......K");
        view(ECONOMY, "Play Connect four", "....S....", CARDS, CARDS, CARDS, "C.CCCCC..", "K..K.K..K");
        view(ECONOMY, "Pig race", CARDS, CARDS, CARDS, CARDS, "S...S...S", "KKKKKKKKK");
        view(ECONOMY, "Connect four", "SCCCCCCCS", "SCCCCCCCS", "SCCCCCCCS", ".CCCCCCC.", "SCCCCCCCS", "KCCCCCCCK");

        view(DAILY, "Daily Rewards", "K...C...S", ".CCCCCCC.", ".........");
        view(DAILY, "Daily Rewards", "K...C...S", ".CCCCCCC.", ".CCCCCCC.", ".........");
        view(DAILY, "Daily Rewards", "K...C...S", ".CCCCCCC.", ".CCCCCCC.", ".CCCCCCC.", ".CCCCCCC.", ".CC......");

        view(LEVELING, "Level", "....S....", "..C.C.C..", "..S.C.S..");
        view(LEVELING, "Today", "K...K....", ".C.C.C.C.", CARDS, CARDS, "....K....");
        view(LEVELING, "Daily Challenges", "K...S....", CARDS, CARDS, CARDS, CARDS);
        view(LEVELING, "Wardrobe", "SSSSSSSSS", CARDS, CARDS, CARDS, CARDS, "KKSSSSS.K");

        view(RTP, "RTP Hub", CARDS, CARDS, CARDS, CARDS, CARDS, "KK.KKK.SK");

        view(LIMITS, "Block limits", CARDS, CARDS, CARDS, CARDS, CARDS, "KS.KKK.KK");
    }

    private record Key(String title, int rows) {
    }

    private record View(MenuKind kind, String slots) {
    }

    private static void view(MenuKind kind, String title, String... rows) {
        VIEWS.put(new Key(title, rows.length), new View(kind, String.join("", rows)));
    }

    public static MenuKind detect(String title, int rows) {
        View view = VIEWS.get(new Key(title, rows));
        return view == null ? GENERIC : view.kind;
    }

    // Player shops use a free-form title, so only the complete customer toolbar identifies one.
    public static boolean detectShop(int rows, IntFunction<String> slotName) {
        return rows == 6
                && "Browse shops".equals(slotName.apply(36))
                && "Categories".equals(slotName.apply(37))
                && startsWith(slotName.apply(38), "Sort: ")
                && "Search".equals(slotName.apply(39))
                && isToggle(slotName.apply(40), "Favorites only: ")
                && isToggle(slotName.apply(41), "Featured only: ")
                && "Buy orders".equals(slotName.apply(42))
                && isFavoriteButton(slotName.apply(44))
                && "Back".equals(slotName.apply(46))
                && "Inbox".equals(slotName.apply(47))
                && startsWith(slotName.apply(49), "Balance: ")
                && "My shop".equals(slotName.apply(51));
    }

    private static boolean startsWith(String name, String prefix) {
        return name != null && name.length() > prefix.length() && name.startsWith(prefix);
    }

    private static boolean isToggle(String name, String prefix) {
        return (prefix + "on").equals(name) || (prefix + "off").equals(name);
    }

    private static boolean isFavoriteButton(String name) {
        return "Add to favorites".equals(name) || "Remove from favorites".equals(name);
    }

    public Role role(String title, int rows, int slot) {
        if (slot < 0 || slot >= rows * COLUMNS) {
            return Role.HIDDEN;
        }
        View view = VIEWS.get(new Key(title, rows));
        if (view == null || view.kind != this) {
            return Role.CARD;
        }
        return switch (view.slots.charAt(slot)) {
            case 'C' -> Role.CARD;
            case 'S' -> Role.SIDEBAR;
            case 'K' -> Role.CONTROL;
            default -> Role.HIDDEN;
        };
    }
}
