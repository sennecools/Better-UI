package com.senne.betterui;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.AbstractSkullBlock;
import net.minecraft.world.level.block.Block;
import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.Nullable;

/** Turns a text or id from a server into a real item, or EMPTY. The stacks are shared, so never change one. */
final class Pictures {
    private static final int REMEMBERED = 256;
    static final int READ_PER_TICK = 1_000;
    private static final String BREWED = "Potion of Healing II";
    private static final String ANY_EVENT = "minecraft:firework_rocket";
    private static final Map<String, String> EVENTS = Map.of(
            "scavenger_hunt", "minecraft:spyglass",
            "fishing_derby", "minecraft:fishing_rod",
            "trivia", "minecraft:book",
            "word_scramble", "minecraft:name_tag",
            "variety_mob_bounty", "minecraft:iron_sword",
            "precision_craft", "minecraft:crafting_table",
            "type_catch_contest", "cobblemon:poke_ball",
            "battle_blitz", "cobblemon:great_ball",
            "apricorn_harvest", "cobblemon:red_apricorn");
    // Names start with a capital; "blocks" and "hostile mobs" are no names.
    private static final Pattern CHALLENGE = Pattern.compile(
            "(Break|Chop|Collect|Craft|Defeat|Dig|Get|Kill|Mine|Obtain|Slay) (?:(?:\\d[\\d,]*|an?) )?(\\P{Ll}.*)");
    private static final Set<String> AGAINST_MOBS = Set.of("Defeat", "Kill", "Slay");
    private static final String WHOLE = "(?:\\d{1,3}(?:,\\d{3})+|\\d+)";
    private static final String MONEY = WHOLE + "(?:\\.\\d+)?";
    // An item name can hold a comma itself, so only a comma before the next amount ends a part.
    private static final Pattern NEXT_REWARD = Pattern.compile(
            ", (?=\\+\\d|\\$" + MONEY + "(?:, |$)|" + MONEY + " coins?\\b|" + WHOLE + "(?:x | XP\\b))");
    private static final Pattern REWARD = Pattern.compile(
            "(?<dollars>\\$" + MONEY + ")|(?<coins>" + MONEY + ") coins?|(?<xp>" + WHOLE + ") XP|(?<count>" + WHOLE + ")x (?<item>.+)");

    private static Index index = new Index();
    private static Answers answers = new Answers();

    private Pictures() {
    }

    /** Next to an icon or a stack the text is only the amount, with its dollar sign if it has one. A part that is not known has its own whole text. */
    record Reward(@Nullable ShopArt.Icon icon, ItemStack stack, String text) {
    }

    /** The name of a step of Better-Events, or a whole id. */
    static ItemStack item(String name) {
        return answers.items.computeIfAbsent(name, Pictures::findItem);
    }

    /** The name of a step of Better-Events, or a whole id: the head of the mob, else its spawn egg. */
    static ItemStack mob(String name) {
        return answers.mobs.computeIfAbsent(name, Pictures::findMob);
    }

    /** The id is empty on older servers. An event that is not known gets the picture for any event. */
    static ItemStack event(String id, String title) {
        return answers.events.computeIfAbsent(List.of(id, title), key -> findEvent(id, title));
    }

    /** The thing in the title, else the picture of the kind of challenge. */
    static ItemStack challenge(String title, String kindIcon) {
        return answers.challenges.computeIfAbsent(List.of(title, kindIcon), key -> findChallenge(title, kindIcon));
    }

    static ItemStack subject(HubExtras.Subject subject) {
        return answers.subjects.computeIfAbsent(subject, Pictures::findSubject);
    }

    static List<Reward> rewards(String value) {
        return value.isBlank() ? List.of() : answers.rewards.computeIfAbsent(value,
                parts -> NEXT_REWARD.splitAsStream(parts).map(Pictures::reward).toList());
    }

    /** Reads the next names. Until all are read only sure names of the game itself have a picture; then every answer is found again. */
    static void tick() {
        if (!index.complete() && index.read(READ_PER_TICK)) {
            answers = new Answers();
        }
    }

    /** On logout: the answers hold texts of that server, but the names are only those of the installed mods. */
    static void loggedOut() {
        answers = new Answers();
    }

    /** After a resource reload: another language can have other names. */
    static void clear() {
        index = new Index();
        answers = new Answers();
    }

    private static ItemStack findItem(String name) {
        if (name.equals(BREWED)) {
            return potion(Potions.STRONG_HEALING);
        }
        return isId(name) ? byId(HubExtras.Kind.ITEM, name) : one(index.items.byPath(name), Pictures::stack);
    }

    private static ItemStack findMob(String name) {
        return isId(name) ? byId(HubExtras.Kind.ENTITY, name) : one(index.mobs.byPath(name), Pictures::creature);
    }

    private static ItemStack findEvent(String id, String title) {
        if (id.isBlank() && title.isBlank()) {
            return ItemStack.EMPTY;
        }
        String known = EVENTS.getOrDefault(id, EVENTS.getOrDefault(path(title), ANY_EVENT));
        ItemStack picture = byId(HubExtras.Kind.ITEM, known);
        return picture.isEmpty() ? byId(HubExtras.Kind.ITEM, ANY_EVENT) : picture;
    }

    private static ItemStack findChallenge(String title, String kindIcon) {
        Matcher words = CHALLENGE.matcher(title.lines().findFirst().orElse(""));
        ItemStack thing = ItemStack.EMPTY;
        if (words.matches()) {
            String name = words.group(2);
            thing = AGAINST_MOBS.contains(words.group(1))
                    ? one(index.mobs.counted(name), Pictures::creature)
                    : one(index.items.counted(name), Pictures::stack);
        }
        return thing.isEmpty() ? byId(HubExtras.Kind.ITEM, kindIcon) : thing;
    }

    private static ItemStack findSubject(HubExtras.Subject subject) {
        ResourceLocation id = subject.id();
        return switch (subject.kind()) {
            case ITEM -> either(itemStack(id), blockStack(id));
            case BLOCK -> either(blockStack(id), itemStack(id));
            case ENTITY -> BuiltInRegistries.ENTITY_TYPE.getOptional(id).map(Pictures::creature).orElse(ItemStack.EMPTY);
            case POTION -> BuiltInRegistries.POTION.getHolder(id).map(Pictures::potion).orElse(ItemStack.EMPTY);
        };
    }

    private static Reward reward(String part) {
        Matcher known = REWARD.matcher(part);
        if (known.matches()) {
            String coins = known.group("dollars") == null ? known.group("coins") : known.group("dollars");
            if (coins != null) {
                return new Reward(ShopArt.Icon.COIN, ItemStack.EMPTY, coins);
            }
            if (known.group("xp") != null) {
                return new Reward(ShopArt.Icon.XP, ItemStack.EMPTY, known.group("xp"));
            }
            ItemStack stack = one(index.items.byTitle(known.group("item")), Pictures::stack);
            if (!stack.isEmpty()) {
                return new Reward(null, stack, known.group("count"));
            }
        }
        return new Reward(null, ItemStack.EMPTY, part);
    }

    private static boolean isId(String name) {
        return name.indexOf(ResourceLocation.NAMESPACE_SEPARATOR) >= 0;
    }

    private static ItemStack byId(HubExtras.Kind kind, String text) {
        ResourceLocation id = ResourceLocation.tryParse(text);
        return id == null ? ItemStack.EMPTY : findSubject(new HubExtras.Subject(kind, id));
    }

    private static ItemStack itemStack(ResourceLocation id) {
        return BuiltInRegistries.ITEM.getOptional(id).map(Pictures::stack).orElse(ItemStack.EMPTY);
    }

    private static ItemStack blockStack(ResourceLocation id) {
        return BuiltInRegistries.BLOCK.getOptional(id).map(block -> stack(block.asItem())).orElse(ItemStack.EMPTY);
    }

    private static ItemStack either(ItemStack first, ItemStack second) {
        return first.isEmpty() ? second : first;
    }

    private static ItemStack stack(@Nullable Item item) {
        return item == null || item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
    }

    private static ItemStack potion(Holder<Potion> potion) {
        return PotionContents.createItemStack(Items.POTION, potion);
    }

    private static ItemStack creature(EntityType<?> type) {
        if (type == EntityType.ENDER_DRAGON) {
            return stack(Items.DRAGON_HEAD);
        }
        ResourceLocation id = EntityType.getKey(type);
        Optional<Item> head = Stream.of("_head", "_skull")
                .flatMap(end -> BuiltInRegistries.ITEM.getOptional(id.withSuffix(end)).stream())
                .filter(item -> Block.byItem(item) instanceof AbstractSkullBlock)
                .findFirst();
        return stack(head.orElseGet(() -> SpawnEggItem.byId(type)));
    }

    /** Two things with one name have no picture. */
    private static <T> ItemStack one(List<T> found, Function<T, ItemStack> picture) {
        return found.size() == 1 ? picture.apply(found.getFirst()) : ItemStack.EMPTY;
    }

    /** The way back from the title case that Better-Events makes of a path; empty when no path is written like this. */
    private static String path(String name) {
        String path = name.toLowerCase(Locale.ROOT).replace(' ', '_');
        String title = Arrays.stream(path.split("_")).map(StringUtils::capitalize).collect(Collectors.joining(" "));
        return title.equals(name) ? path : "";
    }

    /** The names in the language that is loaded now. */
    record Index(Catalog<Item> items, Catalog<EntityType<?>> mobs) {
        private Index() {
            this(new Catalog<>(BuiltInRegistries.ITEM, item -> Language.getInstance().getOrDefault(item.getDescriptionId())),
                    new Catalog<>(BuiltInRegistries.ENTITY_TYPE, type -> Language.getInstance().getOrDefault(type.getDescriptionId())));
        }

        private boolean complete() {
            return items.complete() && mobs.complete();
        }

        private boolean read(int most) {
            mobs.read(items.read(most));
            return complete();
        }
    }

    /** What was found for the texts of one server, only used by the render thread. */
    private static final class Answers {
        private final Map<String, ItemStack> items = recent();
        private final Map<String, ItemStack> mobs = recent();
        private final Map<List<String>, ItemStack> events = recent();
        private final Map<List<String>, ItemStack> challenges = recent();
        private final Map<HubExtras.Subject, ItemStack> subjects = recent();
        private final Map<String, List<Reward>> rewards = recent();
    }

    private static <K, V> Map<K, V> recent() {
        return new LinkedHashMap<>(16, 0.75F, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
                return size() > REMEMBERED;
            }
        };
    }

    /** All things with a name: those of the game itself, and only when it has none those of the mods. */
    static final class Catalog<T> {
        private final Registry<T> registry;
        private final Function<T, String> title;
        private final Names<T> vanilla = new Names<>(new HashMap<>(), new HashMap<>());
        private final Names<T> modded;
        // Joining a server only changes the numeric ids of a registry, so this stays valid over ticks.
        @Nullable
        private Iterator<Map.Entry<ResourceKey<T>, T>> unread;

        Catalog(Registry<T> registry, Function<T, String> title) {
            this.registry = registry;
            this.title = title;
            modded = new Names<>(HashMap.newHashMap(registry.size()), HashMap.newHashMap(registry.size()));
        }

        /** Reads at most this many things and returns how many it had left. */
        int read(int most) {
            if (unread == null) {
                unread = registry.entrySet().iterator();
            }
            int left = most;
            for (; left > 0 && unread.hasNext(); left--) {
                Map.Entry<ResourceKey<T>, T> next = unread.next();
                ResourceLocation id = next.getKey().location();
                Names<T> names = id.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE) ? vanilla : modded;
                List<T> one = List.of(next.getValue());
                names.paths.merge(id.getPath(), one, Names::both);
                names.titles.merge(title.apply(next.getValue()), one, Names::both);
            }
            return left;
        }

        boolean complete() {
            return unread != null && !unread.hasNext();
        }

        List<T> byPath(String name) {
            return complete() ? find(names -> names.byPath(name)) : ofTheGame(name).stream().toList();
        }

        /** The name that players read, in the language of this client. */
        List<T> byTitle(String title) {
            return complete() ? find(names -> names.byTitle(title)) : sure(title);
        }

        /** Either kind of name, also as a plural. */
        List<T> counted(String name) {
            return complete() ? find(names -> Names.counted(name, names::named)) : Names.counted(name, this::sure);
        }

        private List<T> find(Function<Names<T>, List<T>> way) {
            List<T> found = way.apply(vanilla);
            return found.isEmpty() ? way.apply(modded) : found;
        }

        /** While names are missing, only a thing of the game itself with this path and this title. */
        private List<T> sure(String name) {
            return ofTheGame(name).filter(thing -> title.apply(thing).equals(name)).stream().toList();
        }

        private Optional<T> ofTheGame(String name) {
            return Optional.ofNullable(ResourceLocation.tryBuild(ResourceLocation.DEFAULT_NAMESPACE, path(name))).flatMap(registry::getOptional);
        }
    }

    private record Names<T>(Map<String, List<T>> paths, Map<String, List<T>> titles) {
        private List<T> byPath(String name) {
            return paths.getOrDefault(path(name), List.of());
        }

        private List<T> byTitle(String title) {
            return titles.getOrDefault(title, List.of());
        }

        private static <T> List<T> counted(String name, Function<String, List<T>> named) {
            List<T> exact = named.apply(name);
            if (!exact.isEmpty() || !name.endsWith("s")) {
                return exact;
            }
            List<T> single = named.apply(StringUtils.chop(name));
            return name.endsWith("es") ? both(single, named.apply(name.substring(0, name.length() - 2))) : single;
        }

        private List<T> named(String name) {
            return both(byTitle(name), byPath(name));
        }

        /** At most two: that is enough to know that a name is not exact. */
        private static <T> List<T> both(List<T> some, List<T> others) {
            return some.size() > 1 ? some : Stream.concat(some.stream(), others.stream()).distinct().limit(2).toList();
        }
    }
}
