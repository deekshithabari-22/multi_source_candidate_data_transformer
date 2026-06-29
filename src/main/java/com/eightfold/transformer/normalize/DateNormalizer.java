package com.eightfold.transformer.normalize;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Normalizes a wide range of human date strings to canonical {@code YYYY-MM}.
 * Returns null for "present"/blank/unparseable inputs - never guesses a month.
 */
public final class DateNormalizer {

    private static final Map<String, String> MONTHS = Map.ofEntries(
            Map.entry("jan", "01"), Map.entry("feb", "02"), Map.entry("mar", "03"),
            Map.entry("apr", "04"), Map.entry("may", "05"), Map.entry("jun", "06"),
            Map.entry("jul", "07"), Map.entry("aug", "08"), Map.entry("sep", "09"),
            Map.entry("oct", "10"), Map.entry("nov", "11"), Map.entry("dec", "12")
    );

    // 2021-03, 2021/03, 2021.03, 2021-3
    private static final Pattern YYYY_MM = Pattern.compile("^(\\d{4})[-/.](\\d{1,2})$");
    // 03/2021, 3-2021
    private static final Pattern MM_YYYY = Pattern.compile("^(\\d{1,2})[-/.](\\d{4})$");
    // just a year
    private static final Pattern YYYY = Pattern.compile("^(\\d{4})$");
    // "March 2021", "Mar 2021", "Sept 2021"
    private static final Pattern MON_YYYY = Pattern.compile("^([A-Za-z]{3,9})\\.?\\s+(\\d{4})$");

    /** @return canonical "YYYY-MM", or null when unknown / "present" / invalid. */
    public String toYearMonth(String raw) {
        if (raw == null) return null;
        String s = raw.trim().toLowerCase();
        if (s.isEmpty() || s.equals("present") || s.equals("current") || s.equals("now")) return null;

        Matcher m;
        if ((m = YYYY_MM.matcher(s)).matches())  return clamp(m.group(1), m.group(2));
        if ((m = MM_YYYY.matcher(s)).matches())  return clamp(m.group(2), m.group(1));
        if ((m = MON_YYYY.matcher(s)).matches()) {
            String mon = MONTHS.get(m.group(1).substring(0, 3));
            return mon == null ? null : m.group(2) + "-" + mon;
        }
        if ((m = YYYY.matcher(s)).matches())     return m.group(1) + "-01";
        return null;
    }

    private String clamp(String year, String month) {
        int mm;
        try { mm = Integer.parseInt(month); } catch (NumberFormatException e) { return null; }
        if (mm < 1 || mm > 12) return null;
        return year + "-" + String.format("%02d", mm);
    }
}

