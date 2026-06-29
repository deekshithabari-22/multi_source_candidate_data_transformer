package com.eightfold.transformer.normalize;

import java.util.Locale;
import java.util.regex.Pattern;

/** Small shared helpers for cleaning free text, names and emails. */
public final class TextNormalizer {
    private static final Pattern EMAIL =
            Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    private static final Pattern WS = Pattern.compile("\\s+");

    private TextNormalizer() {}

    public static String blankToNull(String s) {
        if (s == null) return null;
        String t = WS.matcher(s.trim()).replaceAll(" ");
        return t.isEmpty() ? null : t;
    }

    /** Lower-cased, trimmed email if it looks valid, else null (never invented). */
    public static String normalizeEmail(String raw) {
        if (raw == null) return null;
        String t = raw.trim().toLowerCase(Locale.ENGLISH);
        return EMAIL.matcher(t).matches() ? t : null;
    }

    /** Collapses whitespace and trims; preserves original casing of a name. */
    public static String normalizeName(String raw) {
        return blankToNull(raw);
    }

    /** A case/space-insensitive key for matching names across sources. */
    public static String nameKey(String name) {
        if (name == null) return null;
        return WS.matcher(name.trim().toLowerCase(Locale.ENGLISH)).replaceAll(" ");
    }
}

