package com.eightfold.transformer.normalize;

import com.eightfold.transformer.model.EducationEntry;
import com.eightfold.transformer.model.ExperienceEntry;
import com.eightfold.transformer.model.ExtractedRecord;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Step "normalize": rewrites a per-source {@link ExtractedRecord} into canonical
 * formats - E.164 phones, lower-cased valid emails, ISO-3166 country codes, and
 * YYYY-MM dates. Anything that cannot be normalized becomes null (never invented).
 * Skill canonicalization happens later (at merge) so we can aggregate confidence.
 */
public final class RecordNormalizer {

    private final PhoneNormalizer phone;
    private final DateNormalizer date = new DateNormalizer();
    private final CountryNormalizer country = new CountryNormalizer();

    public RecordNormalizer(String defaultPhoneRegion) {
        this.phone = new PhoneNormalizer(defaultPhoneRegion);
    }

    public ExtractedRecord normalize(ExtractedRecord r) {
        if (r == null) return null;

        r.fullName = TextNormalizer.normalizeName(r.fullName);

        r.emails = dedupe(r.emails.stream().map(TextNormalizer::normalizeEmail).toList());
        r.phones = dedupe(r.phones.stream().map(phone::toE164).toList());

        r.city = TextNormalizer.blankToNull(r.city);
        r.region = TextNormalizer.blankToNull(r.region);
        String iso = country.toIso2(r.country);
        r.country = iso != null ? iso : null; // unknown country => null, not the raw string

        r.headline = TextNormalizer.blankToNull(r.headline);
        r.linkedin = TextNormalizer.blankToNull(r.linkedin);
        r.github = TextNormalizer.blankToNull(r.github);
        r.portfolio = TextNormalizer.blankToNull(r.portfolio);
        r.other = TextNormalizer.blankToNull(r.other);

        List<ExperienceEntry> exp = new ArrayList<>();
        for (ExperienceEntry e : r.experience) {
            e.start = date.toYearMonth(e.start);
            e.end = date.toYearMonth(e.end);
            e.company = TextNormalizer.blankToNull(e.company);
            e.title = TextNormalizer.blankToNull(e.title);
            e.summary = TextNormalizer.blankToNull(e.summary);
            if (e.company != null || e.title != null) exp.add(e);
        }
        r.experience = exp;

        for (EducationEntry ed : r.education) {
            ed.institution = TextNormalizer.blankToNull(ed.institution);
            ed.degree = TextNormalizer.blankToNull(ed.degree);
            ed.field = TextNormalizer.blankToNull(ed.field);
        }
        return r;
    }

    private static List<String> dedupe(List<String> in) {
        Set<String> seen = new LinkedHashSet<>();
        for (String s : in) if (s != null) seen.add(s);
        return new ArrayList<>(seen);
    }
}

