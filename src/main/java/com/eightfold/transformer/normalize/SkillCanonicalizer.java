package com.eightfold.transformer.normalize;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Canonicalizes raw skill tokens (e.g. "js", "reactjs", "AWS") to canonical
 * names ("JavaScript", "React", "Amazon Web Services") using an alias
 * dictionary loaded from {@code resources/skills.json}.
 *
 * <p>Unknown skills are not dropped - they are kept in a stable Title-Cased
 * form and reported as {@code known=false} so confidence scoring can treat them
 * more cautiously (we'd rather keep an honest-but-uncertain skill than invent or
 * silently discard one).
 */
public final class SkillCanonicalizer {

    /** Result of a single canonicalization. */
    public record Result(String canonical, boolean known) {}

    private final Map<String, String> aliasToCanonical = new HashMap<>();

    public SkillCanonicalizer() {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("skills.json")) {
            if (in == null) throw new IllegalStateException("skills.json not found on classpath");
            Map<String, List<String>> dict =
                    new ObjectMapper().readValue(in, new TypeReference<>() {});
            for (Map.Entry<String, List<String>> e : dict.entrySet()) {
                String canonical = e.getKey();
                aliasToCanonical.put(key(canonical), canonical);
                for (String alias : e.getValue()) {
                    aliasToCanonical.put(key(alias), canonical);
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load skills dictionary", e);
        }
    }

    public Result canonicalize(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return null;
        String hit = aliasToCanonical.get(key(trimmed));
        if (hit != null) return new Result(hit, true);
        // Unknown: keep an honest Title-Cased form (sans trailing punctuation).
        String display = trimmed.replaceAll("[\\s.,;:]+$", "");
        return new Result(titleCase(display), false);
    }

    private static String key(String s) {
        // Strip surrounding quotes/whitespace and trailing sentence punctuation,
        // but keep symbol-bearing names intact (C++, C#, .NET).
        String t = s.trim().toLowerCase(Locale.ENGLISH).replaceAll("\\s+", " ");
        t = t.replaceAll("^[\"'\\s]+|[\\s\"'.,;:]+$", "");
        return t;
    }

    private static String titleCase(String s) {
        String[] parts = s.trim().split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(p.charAt(0)));
            sb.append(p.substring(1));
        }
        return sb.toString();
    }
}

