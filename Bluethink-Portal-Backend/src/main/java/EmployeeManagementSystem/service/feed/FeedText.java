package EmployeeManagementSystem.service.feed;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds @mentions and #hashtags in post and comment text. */
public final class FeedText {
    private FeedText() { }

    /** @userId — letters, digits, dot, dash or underscore, not inside an e-mail address. */
    private static final Pattern MENTION = Pattern.compile("(?<![\\p{L}\\p{N}_.@])@([A-Za-z0-9][A-Za-z0-9._-]{1,59})");
    /** #tag — letters, digits or underscore, 2 to 40 long, not part of a link fragment. */
    private static final Pattern TAG = Pattern.compile("(?<![\\p{L}\\p{M}\\p{N}_/&#])#([\\p{L}\\p{M}\\p{N}_]{2,40})(?![\\p{L}\\p{M}\\p{N}_])");
    private static final Pattern VALID_TAG = Pattern.compile("[\\p{L}\\p{M}\\p{N}_]{2,40}");

    /** Mentioned user ids in order, without duplicates, at most 20. */
    public static List<String> mentions(String text) {
        Set<String> out = new LinkedHashSet<>();
        if (text == null) return List.of();
        Matcher m = MENTION.matcher(text);
        while (m.find() && out.size() < 20) out.add(trimDots(m.group(1)));
        return List.copyOf(out);
    }

    /** Hashtags in lower case, in order, without duplicates. */
    public static List<String> tags(String text) {
        Set<String> out = new LinkedHashSet<>();
        if (text == null) return List.of();
        Matcher m = TAG.matcher(text);
        while (m.find() && out.size() < 30) out.add(m.group(1).toLowerCase(Locale.ROOT));
        return List.copyOf(out);
    }

    /** The tag the person asked for, without "#" and in lower case; null when it is not a valid tag. */
    public static String normaliseTag(String raw) {
        if (raw == null) return null;
        String t = raw.trim();
        if (t.startsWith("#")) t = t.substring(1);
        return VALID_TAG.matcher(t).matches() ? t.toLowerCase(Locale.ROOT) : null;
    }

    public static boolean hasTag(String text, String tag) {
        return tag != null && tags(text).contains(tag);
    }

    private static String trimDots(String id) {
        String s = id;
        while (s.endsWith(".") || s.endsWith("-")) s = s.substring(0, s.length() - 1);
        return s;
    }
}
