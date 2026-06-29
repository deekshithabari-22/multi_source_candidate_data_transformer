package com.eightfold.transformer.extract;

import com.eightfold.transformer.model.ExperienceEntry;
import com.eightfold.transformer.model.ExtractedRecord;
import com.eightfold.transformer.model.SourceType;
import com.eightfold.transformer.normalize.TextNormalizer;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * STRUCTURED source. Recruiter CSV export with columns such as:
 * {@code name, email, phone, current_company, title}.
 * Column matching is fuzzy (case/space/underscore-insensitive, with aliases) so
 * slightly different headers still map correctly. Bad rows are skipped, never fatal.
 */
public final class RecruiterCsvExtractor implements SourceExtractor {

    @Override public SourceType type() { return SourceType.RECRUITER_CSV; }

    @Override
    public List<ExtractedRecord> extract(byte[] content) {
        List<ExtractedRecord> out = new ArrayList<>();
        if (content == null || content.length == 0) return out;
        String text = new String(content, StandardCharsets.UTF_8);
        List<List<String>> rows = parseCsv(text);
        if (rows.isEmpty()) return out;

        Map<String, Integer> col = headerIndex(rows.get(0));
        for (int r = 1; r < rows.size(); r++) {
            try {
                ExtractedRecord rec = toRecord(rows.get(r), col);
                if (rec != null) out.add(rec);
            } catch (RuntimeException ignore) {
                // Skip a single malformed row; keep going.
            }
        }
        return out;
    }

    private ExtractedRecord toRecord(List<String> row, Map<String, Integer> col) {
        String name    = get(row, col, "name", "full_name", "candidate");
        String email   = get(row, col, "email", "email_address");
        String phone   = get(row, col, "phone", "mobile", "phone_number");
        String company = get(row, col, "current_company", "company", "employer");
        String title   = get(row, col, "title", "job_title", "role");

        ExtractedRecord rec = new ExtractedRecord(SourceType.RECRUITER_CSV);
        rec.fullName = TextNormalizer.normalizeName(name);
        if (email != null && !email.isBlank()) rec.emails.add(email.trim());
        if (phone != null && !phone.isBlank()) rec.phones.add(phone.trim());

        if (company != null || title != null) {
            ExperienceEntry e = new ExperienceEntry();
            e.company = TextNormalizer.blankToNull(company);
            e.title = TextNormalizer.blankToNull(title);
            if (e.company != null || e.title != null) rec.experience.add(e);
            if (e.title != null && e.company != null) rec.headline = e.title + " at " + e.company;
            else if (e.title != null) rec.headline = e.title;
        }

        // A row with literally nothing useful is not a candidate.
        if (rec.fullName == null && rec.emails.isEmpty() && rec.phones.isEmpty()) return null;
        return rec;
    }

    private static Map<String, Integer> headerIndex(List<String> header) {
        Map<String, Integer> idx = new HashMap<>();
        for (int i = 0; i < header.size(); i++) {
            idx.put(canon(header.get(i)), i);
        }
        return idx;
    }

    private static String get(List<String> row, Map<String, Integer> col, String... keys) {
        for (String k : keys) {
            Integer i = col.get(canon(k));
            if (i != null && i < row.size()) {
                String v = row.get(i);
                if (v != null && !v.isBlank()) return v;
            }
        }
        return null;
    }

    private static String canon(String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.ENGLISH).replaceAll("[\\s_]+", "");
    }

    /** Minimal RFC-4180-ish CSV parser: handles quotes, escaped quotes, embedded commas/newlines. */
    static List<List<String>> parseCsv(String text) {
        List<List<String>> rows = new ArrayList<>();
        List<String> cur = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') { field.append('"'); i++; }
                    else inQuotes = false;
                } else field.append(c);
            } else {
                switch (c) {
                    case '"' -> inQuotes = true;
                    case ',' -> { cur.add(field.toString()); field.setLength(0); }
                    case '\r' -> { /* ignore */ }
                    case '\n' -> { cur.add(field.toString()); field.setLength(0); rows.add(cur); cur = new ArrayList<>(); }
                    default -> field.append(c);
                }
            }
        }
        if (field.length() > 0 || !cur.isEmpty()) { cur.add(field.toString()); rows.add(cur); }
        // Drop fully-empty trailing rows.
        rows.removeIf(rw -> rw.stream().allMatch(s -> s == null || s.isBlank()));
        return rows;
    }
}

