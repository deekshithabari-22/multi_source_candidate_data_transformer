package com.eightfold.transformer.extract;

import com.eightfold.transformer.model.ExtractedRecord;
import com.eightfold.transformer.model.SourceType;
import com.eightfold.transformer.normalize.TextNormalizer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * UNSTRUCTURED source. A GitHub profile, supplied as the JSON returned by the
 * public REST API ({@code /users/{login}} merged with the user's repos). Using a
 * captured JSON payload keeps the run deterministic and offline-friendly while
 * still exercising a real unstructured/public-API source.
 *
 * <p>We derive: full name, headline (bio), github/portfolio links, location, and
 * skills (the set of repo languages - a strong, evidence-backed skill signal).
 */
public final class GithubExtractor implements SourceExtractor {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Override public SourceType type() { return SourceType.GITHUB; }

    @Override
    public List<ExtractedRecord> extract(byte[] content) {
        List<ExtractedRecord> out = new ArrayList<>();
        if (content == null || content.length == 0) return out;
        try {
            JsonNode n = MAPPER.readTree(content);
            ExtractedRecord rec = new ExtractedRecord(SourceType.GITHUB);

            rec.fullName = TextNormalizer.normalizeName(text(n, "name"));
            rec.headline = TextNormalizer.blankToNull(text(n, "bio"));
            rec.github = TextNormalizer.blankToNull(text(n, "html_url"));
            if (rec.github == null) {
                String login = text(n, "login");
                if (login != null) rec.github = "https://github.com/" + login.trim();
            }
            rec.portfolio = normalizeUrl(text(n, "blog"));

            String email = TextNormalizer.normalizeEmail(text(n, "email"));
            if (email != null) rec.emails.add(email);

            applyLocation(rec, text(n, "location"));

            // Skills from repo languages + a topics array if present.
            Set<String> langs = new LinkedHashSet<>();
            JsonNode repos = n.get("repos");
            if (repos != null && repos.isArray()) {
                for (JsonNode r : repos) {
                    String lang = text(r, "language");
                    if (lang != null) langs.add(lang.trim());
                    JsonNode topics = r.get("topics");
                    if (topics != null && topics.isArray()) {
                        for (JsonNode t : topics) {
                            if (t.isTextual() && !t.asText().isBlank()) langs.add(t.asText().trim());
                        }
                    }
                }
            }
            JsonNode topLangs = n.get("languages");
            if (topLangs != null && topLangs.isArray()) {
                for (JsonNode l : topLangs) if (l.isTextual()) langs.add(l.asText().trim());
            }
            rec.skills.addAll(langs);

            boolean empty = rec.fullName == null && rec.github == null
                    && rec.skills.isEmpty() && rec.emails.isEmpty();
            if (!empty) out.add(rec);
        } catch (Exception ignore) {
            // Malformed payload => no records.
        }
        return out;
    }

    private void applyLocation(ExtractedRecord rec, String loc) {
        String s = TextNormalizer.blankToNull(loc);
        if (s == null) return;
        String[] parts = s.split(",");
        rec.city = TextNormalizer.blankToNull(parts[0]);
        if (parts.length >= 2) rec.country = TextNormalizer.blankToNull(parts[parts.length - 1]);
    }

    private static String normalizeUrl(String raw) {
        String s = TextNormalizer.blankToNull(raw);
        if (s == null) return null;
        if (!s.startsWith("http://") && !s.startsWith("https://")) s = "https://" + s;
        return s;
    }

    private static String text(JsonNode n, String key) {
        if (n == null) return null;
        JsonNode v = n.get(key);
        return (v != null && !v.isNull() && v.isValueNode()) ? v.asText() : null;
    }
}

