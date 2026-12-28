package com.senne.betterui;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jetbrains.annotations.Nullable;

/** What the server says on its daily rewards menu. A stack count there is a place in the cycle, so it is never read. */
record DailyCalendar(State state, int today, @Nullable Money reward, boolean mayPayNothing, Streak streak, Opening opening,
                     List<Day> days) {
    static final int BACK = 0;
    static final int ACTION = 4;
    static final int STREAK = 8;
    static final int FIRST_DAY = 9;

    private static final Pattern CLAIM = Pattern.compile("Claim day (\\d{1,9})");
    private static final String LIMIT = "Balance limit: ";

    enum State {
        LOADING, CLAIMING, READY, DONE, FAILED, UNAVAILABLE;

        /** Whether this state comes with the days of the cycle. */
        boolean settled() {
            return this == READY || this == DONE;
        }

        boolean waiting() {
            return this == LOADING || this == CLAIMING;
        }
    }

    enum Status {
        CLAIMED, READY, TOMORROW, UPCOMING
    }

    /** The coins are how large the pile is next to the best ordinary day, 1 to 8, or 0 without a known reward. */
    record Day(int slot, int number, @Nullable Money total, int coins, boolean milestone, Status status) {
        private static final Pattern NAME = Pattern.compile("Day (\\d{1,9})");
        private static final int MOST_COINS = 8;

        private static Status status(List<String> lines) {
            return lines.contains("Claimed") ? Status.CLAIMED
                    : lines.contains("Click to claim") ? Status.READY
                    : lines.contains("Tomorrow") ? Status.TOMORROW : Status.UPCOMING;
        }

        private static int coins(@Nullable Money reward, BigDecimal best) {
            if (reward == null || reward.value().signum() == 0) {
                return 0;
            }
            BigDecimal share = reward.value().multiply(BigDecimal.valueOf(MOST_COINS)).divide(best, 0, RoundingMode.HALF_UP);
            return Math.max(1, share.intValue());
        }
    }

    /** Every part is empty when the server left it out; the rule comes from servers after 2.3.0 only. */
    record Streak(String current, String best, String grace, String rule) {
        static final Streak UNKNOWN = new Streak("", "", "", "");

        private static Streak of(List<String> lines) {
            String rule = lines.stream().filter(line -> !line.contains(": ")).reduce("", (first, last) -> last);
            return new Streak(number(lines, "Current: "), number(lines, "Best: "), number(lines, "Grace days: "), rule);
        }

        private static String number(List<String> lines, String label) {
            String value = after(lines, label);
            return value.matches("\\d{1,9}") ? value : "";
        }
    }

    /** When the next day starts: the moment that was sent, or midnight in the zone of a server that only sends that. */
    record Opening(@Nullable Instant at, @Nullable ZoneId zone, boolean ahead) {
        static final long UNKNOWN = Long.MIN_VALUE;
        private static final Opening NONE = new Opening(null, null, false);
        private static final Pattern MOMENT = Pattern.compile(
                "Next (reset|claim): (\\d{4}-\\d\\d-\\d\\d) (\\d\\d:\\d\\d) \\(UTC([+-]\\d\\d:\\d\\d)\\)");
        // The longest day is the one on which the clock goes back.
        private static final long LONGEST_DAY = Duration.ofHours(25).toMillis();

        private static Opening of(List<String> lines) {
            for (String line : lines) {
                Matcher moment = MOMENT.matcher(line);
                if (moment.matches()) {
                    return new Opening(instant(moment), null, moment.group(1).equals("claim"));
                }
            }
            return new Opening(null, zone(after(lines, "Time zone: ")), false);
        }

        /** Unknown too when the clock of this computer cannot be right, because the time left would be wrong. */
        long millis(long now) {
            if (at == null) {
                return zone == null ? UNKNOWN
                        : Instant.ofEpochMilli(now).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli();
            }
            long left = at.toEpochMilli() - now;
            return left <= 0 || !ahead && left > LONGEST_DAY ? UNKNOWN : at.toEpochMilli();
        }

        @Nullable
        private static Instant instant(Matcher moment) {
            try {
                return OffsetDateTime.of(LocalDate.parse(moment.group(2)), LocalTime.parse(moment.group(3)),
                        ZoneOffset.of(moment.group(4))).toInstant();
            } catch (DateTimeException impossible) {
                return null;
            }
        }

        @Nullable
        private static ZoneId zone(String id) {
            try {
                return id.isEmpty() ? null : ZoneId.of(id);
            } catch (DateTimeException unknown) {
                return null;
            }
        }
    }

    /** An amount as the server wrote it, with the currency before or after the number. */
    record Money(String before, String number, String after, BigDecimal value) {
        private static final Pattern AMOUNT = Pattern.compile("(\\D*)((?:\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.\\d+)?)(|\\D.*)");
        private static final Pattern UNGROUPED = Pattern.compile("\\d{4,}(?:\\.\\d+)?");

        @Nullable
        static Money of(String text) {
            Matcher amount = AMOUNT.matcher(text);
            return !amount.matches() ? null : new Money(amount.group(1), amount.group(2), amount.group(3),
                    new BigDecimal(amount.group(2).replace(",", "")));
        }

        String text() {
            return before + number + after;
        }

        private boolean ungrouped() {
            return UNGROUPED.matcher(number).matches();
        }

        private boolean one() {
            return value.compareTo(BigDecimal.ONE) == 0;
        }

        private Money plus(Money other, Style style) {
            if (other.value.signum() == 0) {
                return this;
            }
            if (value.signum() == 0) {
                return other;
            }
            BigDecimal sum = value.add(other.value);
            int decimals = !style.zeros() && sum.stripTrailingZeros().scale() <= 0 ? 0 : sum.scale();
            String written = String.format(Locale.ROOT, (style.grouped() ? "%,." : "%.") + decimals + "f", sum);
            return new Money(before, written, style.after(sum.compareTo(BigDecimal.ONE) == 0, after), sum);
        }
    }

    /** How this server writes money, learned from its own amounts; a name it did not use yet is null. */
    private record Style(boolean grouped, boolean zeros, @Nullable String singular, @Nullable String plural) {
        private static final Pattern ZEROS = Pattern.compile(".*\\.0+");

        static Style of(List<Money> amounts) {
            return new Style(amounts.stream().noneMatch(Money::ungrouped),
                    amounts.stream().anyMatch(amount -> ZEROS.matcher(amount.number()).matches()),
                    amounts.stream().filter(Money::one).map(Money::after).findFirst().orElse(null),
                    amounts.stream().filter(amount -> !amount.one()).map(Money::after).findFirst().orElse(null));
        }

        // Without an example only the standard currency has a known other form.
        String after(boolean one, String part) {
            String known = one ? singular : plural;
            if (known != null) {
                return known;
            }
            return !part.equals(" coin") && !part.equals(" coins") ? part : one ? " coin" : " coins";
        }
    }

    // A reward line without its bonus line would understate the day, so an unreadable bonus makes the total unknown.
    private record Reward(@Nullable Money ordinary, @Nullable Money bonus, boolean milestone) {
        static Reward of(List<String> lines) {
            String bonus = after(lines, "Milestone bonus: ");
            return new Reward(Money.of(after(lines, "Reward: ")), Money.of(bonus), !bonus.isEmpty());
        }

        @Nullable
        Money total(Style style) {
            if (!milestone || ordinary == null) {
                return ordinary;
            }
            return bonus == null ? null : ordinary.plus(bonus, style);
        }

        Stream<Money> amounts() {
            return Stream.of(Optional.ofNullable(ordinary), Optional.ofNullable(bonus)).flatMap(Optional::stream);
        }
    }

    DailyCalendar {
        days = List.copyOf(days);
    }

    /** Null when these are not the items of a daily rewards menu, or when its days are missing. */
    @Nullable
    static DailyCalendar of(List<MenuEntry> entries) {
        MenuEntry action = entry(entries, ACTION);
        if (action == null) {
            return null;
        }
        String name = MenuPainter.clean(action.name());
        return switch (name) {
            case "Loading..." -> without(State.LOADING);
            case "Claiming..." -> without(State.CLAIMING);
            case "Could not load your streak" -> without(State.FAILED);
            case "Economy unavailable" -> without(State.UNAVAILABLE);
            case "Claimed today", "Already claimed" -> settled(entries, action, 0);
            default -> {
                Matcher claim = CLAIM.matcher(name);
                yield claim.matches() ? settled(entries, action, Integer.parseInt(claim.group(1))) : null;
            }
        };
    }

    @Nullable
    static MenuEntry entry(List<MenuEntry> entries, int slot) {
        return entries.stream().filter(entry -> entry.slot() == slot).findFirst().orElse(null);
    }

    /** The place of a day in the list, or -1. */
    int index(int number) {
        for (int i = 0; i < days.size(); i++) {
            if (days.get(i).number() == number) {
                return i;
            }
        }
        return -1;
    }

    /** The day after today, or null when it belongs to the next cycle. */
    @Nullable
    Day next() {
        int index = index(today + 1);
        return index < 0 ? null : days.get(index);
    }

    private static DailyCalendar without(State state) {
        return new DailyCalendar(state, 0, null, false, Streak.UNKNOWN, Opening.NONE, List.of());
    }

    // The claimed day has no number on its button, but it is the last claimed one of the cycle.
    @Nullable
    private static DailyCalendar settled(List<MenuEntry> entries, MenuEntry action, int claimable) {
        List<String> lines = lines(action);
        Reward reward = Reward.of(lines);
        List<MenuEntry> named = entries.stream()
                .filter(entry -> entry.slot() >= FIRST_DAY && Day.NAME.matcher(MenuPainter.clean(entry.name())).matches()).toList();
        List<Reward> rewards = named.stream().map(entry -> Reward.of(lines(entry))).toList();
        Style style = Style.of(Stream.concat(Stream.of(reward), rewards.stream()).flatMap(Reward::amounts).toList());
        BigDecimal best = rewards.stream().filter(each -> each.ordinary() != null).map(each -> each.ordinary().value())
                .reduce(BigDecimal.ZERO, BigDecimal::max);
        List<Day> days = new ArrayList<>();
        int claimed = 0;
        for (int i = 0; i < named.size(); i++) {
            MenuEntry entry = named.get(i);
            Reward each = rewards.get(i);
            Status status = Day.status(lines(entry));
            int number = Integer.parseInt(MenuPainter.clean(entry.name()).substring("Day ".length()));
            days.add(new Day(entry.slot(), number, each.total(style), Day.coins(each.ordinary(), best), each.milestone(), status));
            claimed = status == Status.CLAIMED ? Math.max(claimed, number) : claimed;
        }
        boolean done = claimable == 0;
        if (days.isEmpty() || done && claimed == 0) {
            return null;
        }
        MenuEntry book = entry(entries, STREAK);
        List<String> facts = book == null ? List.of() : lines(book);
        return new DailyCalendar(done ? State.DONE : State.READY, done ? claimed : claimable, reward.total(style),
                lines.stream().anyMatch(line -> line.startsWith(LIMIT)), Streak.of(facts), Opening.of(facts), days);
    }

    private static List<String> lines(MenuEntry entry) {
        return entry.lore().lines().map(MenuPainter::clean).filter(line -> !line.isEmpty()).toList();
    }

    private static String after(List<String> lines, String label) {
        return lines.stream().filter(line -> line.startsWith(label)).findFirst().map(line -> line.substring(label.length())).orElse("");
    }
}
