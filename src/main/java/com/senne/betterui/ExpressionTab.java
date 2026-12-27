package com.senne.betterui;

import com.senne.betterui.ExpressionCatalog.Result;
import com.senne.betterui.ExpressionGrid.Section;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Stream;
import org.jetbrains.annotations.Nullable;

/** The tabs of the picker and what each of them offers for a search. */
enum ExpressionTab {
    GIFS("GIFs", "Find the perfect GIF"),
    STICKERS("Stickers", "Find the perfect sticker"),
    EMOJI("Emoji", "Find the perfect emoji");

    static final String SERVER = "Server";
    static final String FREQUENT = "Frequently Used";
    static final String FAVORITES = "Favorites";
    static final String TRENDING = "Trending";
    static final String RESULTS = "Search Results";
    static final String BUILT_IN = "Built-in GIFs (search limit reached)";
    private static final String LIMITED = "Too many searches, try again soon";
    private static final String KLIPY_PROMPT = "Search KLIPY";

    final String label;
    private final String prompt;

    ExpressionTab(String label, String prompt) {
        this.label = label;
        this.prompt = prompt;
    }

    /** Something to pick, with the image that stands for it. */
    sealed interface Item {
        String label();

        @Nullable
        String image();
    }

    record Emoji(String name) implements Item {
        @Override
        public String label() {
            return EmotePicker.token(name);
        }

        @Override
        @Nullable
        public String image() {
            return EmoteCatalog.url(name);
        }
    }

    record Sticker(ExpressionCatalog.Sticker sticker) implements Item {
        @Override
        public String label() {
            return sticker.name();
        }

        @Override
        public String image() {
            return sticker.url();
        }
    }

    record Gif(ExpressionCatalog.Gif gif) implements Item {
        @Override
        public String label() {
            return gif.title().isBlank() ? "GIF" : gif.title();
        }

        @Override
        public String image() {
            return gif.previewUrl();
        }

        boolean sendable() {
            return !gif.url().isEmpty();
        }

        boolean keepable() {
            return sendable() && !gif.previewUrl().isEmpty();
        }
    }

    ExpressionTab step(int step) {
        return values()[Math.floorMod(ordinal() + step, values().length)];
    }

    /** What the empty search box says; Klipy requires its own text while it supplies the GIFs. */
    String prompt(String query) {
        return this == GIFS && ExpressionCatalog.gifs(query).klipy() ? KLIPY_PROMPT : prompt;
    }

    /** What to show now; ask again every frame, because polling is what loads the stickers and GIFs. */
    List<Section> sections(String query, int columns) {
        return switch (this) {
            case GIFS -> gifs(query, ExpressionCatalog.gifs(query), ExpressionFavorites.gifs());
            case STICKERS -> stickers(query, ExpressionCatalog.stickers(), ExpressionFavorites.frequentStickers(), columns);
            case EMOJI -> emoji(query, EmoteCatalog.names(), ExpressionFavorites.frequentEmoji(), columns);
        };
    }

    static List<Section> emoji(String query, List<String> names, List<String> frequent, int columns) {
        String wanted = query.replace(":", "");
        List<Item> found = items(matching(names, Function.identity(), wanted), Emoji::new);
        String note = names.isEmpty() ? "No emoji loaded yet" : found.isEmpty() ? "No emoji match your search" : null;
        List<Item> used = items(frequent.stream().filter(names::contains).limit(columns).toList(), Emoji::new);
        return withFrequent(wanted, used, new Section(SERVER, found, note));
    }

    static List<Section> stickers(String query, Result<ExpressionCatalog.Sticker> result, List<String> frequent, int columns) {
        List<ExpressionCatalog.Sticker> all = result.items();
        List<Item> found = items(matching(all, ExpressionCatalog.Sticker::name, query), Sticker::new);
        String empty = all.isEmpty() ? "No stickers yet" : "No stickers match your search";
        List<Item> used = items(frequent.stream()
                .map(id -> all.stream().filter(sticker -> sticker.id().equals(id)).findFirst().orElse(null))
                .filter(Objects::nonNull)
                .limit(columns)
                .toList(), Sticker::new);
        String note = found.isEmpty() ? note(result, "stickers", empty) : null;
        return withFrequent(query, used, new Section(SERVER, found, note));
    }

    static List<Section> gifs(String query, Result<ExpressionCatalog.Gif> result, List<ExpressionCatalog.Gif> favorites) {
        List<Section> sections = new ArrayList<>();
        List<Item> kept = items(matching(favorites, ExpressionCatalog.Gif::title, query), Gif::new);
        if (!kept.isEmpty()) {
            sections.add(new Section(FAVORITES, kept, null));
        }
        String title = result.limited() && !result.klipy() ? BUILT_IN : query.isBlank() ? TRENDING : RESULTS;
        sections.add(new Section(title, items(result.items(), Gif::new), gifNote(result)));
        return sections;
    }

    @Nullable
    private static String gifNote(Result<ExpressionCatalog.Gif> result) {
        boolean empty = result.items().isEmpty();
        if (!result.limited()) {
            return empty ? note(result, "GIFs", "No GIFs found") : note(result, "more GIFs", null);
        }
        if (result.klipy()) {
            return LIMITED;
        }
        // The title above the built-in GIFs already says why they are there.
        return !empty ? null : result.loading() ? "Loading built-in GIFs..." : LIMITED;
    }

    // A search leaves the frequent ones out, since they would only repeat the matches.
    private static List<Section> withFrequent(String query, List<Item> frequent, Section all) {
        return query.isBlank() && !frequent.isEmpty() ? List.of(new Section(FREQUENT, frequent, null), all) : List.of(all);
    }

    @Nullable
    private static String note(Result<?> result, String kind, @Nullable String complete) {
        return result.loading() ? "Loading " + kind + "..." : result.failed() ? "Could not load " + kind : complete;
    }

    private static <T> List<Item> items(List<T> values, Function<T, Item> item) {
        return values.stream().map(item).toList();
    }

    // Names that start with the query come first.
    private static <T> List<T> matching(List<T> values, Function<T, String> name, String query) {
        String wanted = query.strip().toLowerCase(Locale.ROOT);
        List<T> found = values.stream().filter(value -> lower(name.apply(value)).contains(wanted)).toList();
        return Stream.concat(
                found.stream().filter(value -> lower(name.apply(value)).startsWith(wanted)),
                found.stream().filter(value -> !lower(name.apply(value)).startsWith(wanted))).toList();
    }

    private static String lower(String name) {
        return name.toLowerCase(Locale.ROOT);
    }
}
