package com.eightfold.transformer.extract;

import com.eightfold.transformer.model.ExtractedRecord;
import com.eightfold.transformer.model.SourceType;
import com.eightfold.transformer.normalize.TextNormalizer;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * UNSTRUCTURED source. Free-text recruiter notes (.txt). We pull out structured
 * signals with conservative regexes: name, emails, phones, years of experience,
 * and an explicit skills list. Free text is the LEAST trusted source, so it
 * mostly fills gaps rather than overriding structured data.
 */
public final class RecruiterNotesExtractor implements SourceExtractor {

    private static final Pattern EMAIL =
            Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    private static final Pattern PHONE =
            Pattern.compile("(\\+?\\d[\\d\\-\\s().]{7,}\\d)");
    private static final Pattern YEARS =
            Pattern.compile("(\\d{1,2}(?:\\.\\d)?)\\s*\\+?\\s*years?", Pattern.CASE_INSENSITIVE);
    private static final Pattern SKILLS_LINE =
            Pattern.compile("(?:skills|strong in|expertise|proficient in|tech stack)\\s*[:\\-]\\s*(.+)",
                    Pattern.CASE_INSENSITIVE);
    private static final Pattern NAME_LINE =
            Pattern.compile("(?:name|candidate)\\s*[:\\-]\\s*(.+)", Pattern.CASE_INSENSITIVE);

    @Override public SourceType type() { return SourceType.RECRUITER_NOTES; }

    @Override
    public List<ExtractedRecord> extract(byte[] content) {
        List<ExtractedRecord> out = new ArrayList<>();
        if (content == null || content.length == 0) return out;
        String text = new String(content, StandardCharsets.UTF_8);
        ExtractedRecord rec = new ExtractedRecord(SourceType.RECRUITER_NOTES);

        // Name: explicit "Name:" line wins, else the first non-empty line if it
        // looks like a person's name (2-4 capitalized-ish words, no @).
        Matcher nm = NAME_LINE.matcher(text);
        if (nm.find()) {
            rec.fullName = TextNormalizer.normalizeName(nm.group(1));
        } else {
            for (String line : text.split("\\r?\\n")) {
                String t = line.trim();
                if (t.isEmpty()) continue;
                if (!t.contains("@") && t.split("\\s+").length <= 4 && t.matches("[A-Za-z .'-]+")) {
                    rec.fullName = TextNormalizer.normalizeName(t);
                }
                break;
            }
        }

        for (Matcher m = EMAIL.matcher(text); m.find(); ) {
            String e = TextNormalizer.normalizeEmail(m.group());
            if (e != null && !rec.emails.contains(e)) rec.emails.add(e);
        }
        for (Matcher m = PHONE.matcher(text); m.find(); ) {
            String p = m.group().trim();
            if (p.replaceAll("\\D", "").length() >= 8) rec.phones.add(p);
        }

        Matcher ym = YEARS.matcher(text);
        if (ym.find()) {
            try { rec.yearsExperience = Double.parseDouble(ym.group(1)); }
            catch (NumberFormatException ignore) {}
        }

        Matcher sm = SKILLS_LINE.matcher(text);
        if (sm.find()) {
            for (String s : sm.group(1).split("[,;/]")) {
                String v = TextNormalizer.blankToNull(s);
                if (v != null) rec.skills.add(v);
            }
        }

        boolean empty = rec.fullName == null && rec.emails.isEmpty()
                && rec.phones.isEmpty() && rec.skills.isEmpty() && rec.yearsExperience == null;
        if (!empty) out.add(rec);
        return out;
    }
}

