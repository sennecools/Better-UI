package com.senne.betterui;

import java.util.Comparator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.Nullable;

/** A release number such as 3.3.0. Every other text is refused, so it is also safe in a file name. */
record ModVersion(int major, int minor, int patch) implements Comparable<ModVersion> {
    private static final String NUMBER = "(0|[1-9][0-9]{0,4})";
    private static final Pattern FORMAT = Pattern.compile(NUMBER + "\\." + NUMBER + "\\." + NUMBER);
    private static final Comparator<ModVersion> ORDER = Comparator.comparingInt(ModVersion::major)
            .thenComparingInt(ModVersion::minor)
            .thenComparingInt(ModVersion::patch);

    @Nullable
    static ModVersion parse(String text) {
        Matcher matcher = FORMAT.matcher(text);
        return matcher.matches() ? new ModVersion(number(matcher, 1), number(matcher, 2), number(matcher, 3)) : null;
    }

    private static int number(Matcher matcher, int group) {
        return Integer.parseInt(matcher.group(group));
    }

    boolean isNewerThan(ModVersion other) {
        return compareTo(other) > 0;
    }

    @Override
    public int compareTo(ModVersion other) {
        return ORDER.compare(this, other);
    }

    @Override
    public String toString() {
        return major + "." + minor + "." + patch;
    }
}
