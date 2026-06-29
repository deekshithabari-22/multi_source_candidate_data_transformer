package com.eightfold.transformer.normalize;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Maps country names / common aliases to ISO-3166-1 alpha-2 codes.
 * Uses the JVM's {@link Locale} tables as the backbone and adds a few common
 * aliases. Returns null when the country cannot be resolved.
 */
public final class CountryNormalizer {
    private final Map<String, String> byName = new HashMap<>();

    public CountryNormalizer() {
        for (String cc : Locale.getISOCountries()) {
            Locale l = new Locale("", cc);
            byName.put(norm(l.getDisplayCountry(Locale.ENGLISH)), cc);
            byName.put(norm(cc), cc); // already a code
        }
        // Common aliases / informal spellings.
        byName.put("usa", "US");
        byName.put("us", "US");
        byName.put("u.s.a.", "US");
        byName.put("united states of america", "US");
        byName.put("uk", "GB");
        byName.put("u.k.", "GB");
        byName.put("england", "GB");
        byName.put("great britain", "GB");
        byName.put("uae", "AE");
        byName.put("south korea", "KR");
        byName.put("russia", "RU");
    }

    /** @return ISO-3166 alpha-2 code, or null if unknown. */
    public String toIso2(String raw) {
        if (raw == null) return null;
        String key = norm(raw);
        if (key.isEmpty()) return null;
        return byName.get(key);
    }

    private static String norm(String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.ENGLISH);
    }
}

