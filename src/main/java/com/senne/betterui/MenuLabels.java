package com.senne.betterui;

import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

final class MenuLabels {
    private static final Pattern PAGE = Pattern.compile("Page (\\d+) (?:of|/) (\\d+)");
    private static final Pattern FACT = Pattern.compile("[^:]+: (.+)");
    private static final Pattern TOGGLE = Pattern.compile("(.+): (on|off)");
    private static final Map<String, List<String>> NAVIGATION = Map.of(
            "Back", List.of("← Back", "Back", "←"),
            "Back to lobby", List.of("← Back to lobby", "← Lobby", "Lobby", "←"),
            "Previous page", List.of("‹ Prev", "Prev", "‹"),
            "Next page", List.of("Next ›", "Next", "›"),
            "Close", List.of("✕ Close", "Close", "✕"));
    private static final Map<String, String> SHORT = Map.ofEntries(
            Map.entry("Add to favorites", "Favorite"),
            Map.entry("Remove from favorites", "Unfavorite"),
            Map.entry("Browse shops", "Shops"),
            Map.entry("Buy an extra slot", "Extra slot"),
            Map.entry("Create admin shop", "New shop"),
            Map.entry("Create challenge", "Create"),
            Map.entry("Main menu", "Menu"),
            Map.entry("Marketplace", "Market"),
            Map.entry("New buy order", "New order"),
            Map.entry("Place buy order", "Place order"),
            Map.entry("Remove listing", "Remove"),
            Map.entry("View as customer", "Preview"));

    private MenuLabels() {
    }

    record Toggle(String label, boolean on) {
        static Toggle parse(String name) {
            Matcher toggle = TOGGLE.matcher(name);
            return toggle.matches() ? new Toggle(toggle.group(1), toggle.group(2).equals("on")) : null;
        }
    }

    static boolean isNavigation(String name) {
        return NAVIGATION.containsKey(name) || PAGE.matcher(name).matches();
    }

    /** The texts a button may show, from most to least complete. */
    static List<String> button(String name, List<String> notes) {
        // Checked before the page note, because a page button's note holds the page it leads to.
        List<String> navigation = NAVIGATION.get(name);
        if (navigation != null) {
            return navigation;
        }
        List<String> page = Stream.concat(Stream.of(name), notes.stream())
                .map(PAGE::matcher)
                .filter(Matcher::matches)
                .findFirst()
                .map(found -> List.of("Page " + found.group(1) + " / " + found.group(2), found.group(1) + "/" + found.group(2)))
                .orElse(List.of());
        if (!page.isEmpty()) {
            return page;
        }
        String shorter = SHORT.get(name);
        if (shorter != null) {
            return List.of(name, shorter);
        }
        Matcher fact = FACT.matcher(name);
        return fact.matches() ? List.of(name, fact.group(1)) : List.of(name);
    }
}
