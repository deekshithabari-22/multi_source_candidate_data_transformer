package com.eightfold.transformer.project;

import com.eightfold.transformer.model.*;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Validates a {@link CanonicalProfile} against the default schema invariants
 * BEFORE it is returned/serialized. Guarantees the output is well-formed:
 * E.164 phones, ISO-3166 alpha-2 countries, YYYY-MM dates, confidences in [0,1].
 */
public final class DefaultSchemaValidator {

    private static final Pattern E164 = Pattern.compile("^\\+[1-9]\\d{1,14}$");
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final Pattern YYYY_MM = Pattern.compile("^\\d{4}-(0[1-9]|1[0-2])$");
    private static final Pattern ISO2 = Pattern.compile("^[A-Z]{2}$");

    public static class ValidationException extends RuntimeException {
        public final List<String> issues;
        public ValidationException(List<String> issues) {
            super("Schema validation failed: " + issues);
            this.issues = issues;
        }
    }

    public void validate(CanonicalProfile p) {
        List<String> issues = new ArrayList<>();
        if (p.candidate_id == null || p.candidate_id.isBlank()) issues.add("candidate_id is required");

        for (int i = 0; i < p.emails.size(); i++) {
            if (!EMAIL.matcher(p.emails.get(i)).matches()) issues.add("emails[" + i + "] is not a valid email: " + p.emails.get(i));
        }
        for (int i = 0; i < p.phones.size(); i++) {
            if (!E164.matcher(p.phones.get(i)).matches()) issues.add("phones[" + i + "] is not E.164: " + p.phones.get(i));
        }
        if (p.location.country != null && !ISO2.matcher(p.location.country).matches())
            issues.add("location.country is not ISO-3166 alpha-2: " + p.location.country);

        for (int i = 0; i < p.experience.size(); i++) {
            ExperienceEntry e = p.experience.get(i);
            if (e.start != null && !YYYY_MM.matcher(e.start).matches()) issues.add("experience[" + i + "].start not YYYY-MM: " + e.start);
            if (e.end != null && !YYYY_MM.matcher(e.end).matches()) issues.add("experience[" + i + "].end not YYYY-MM: " + e.end);
        }
        for (int i = 0; i < p.skills.size(); i++) {
            Skill s = p.skills.get(i);
            if (s.name == null || s.name.isBlank()) issues.add("skills[" + i + "].name is blank");
            if (s.confidence < 0 || s.confidence > 1) issues.add("skills[" + i + "].confidence out of range: " + s.confidence);
        }
        if (p.overall_confidence < 0 || p.overall_confidence > 1)
            issues.add("overall_confidence out of range: " + p.overall_confidence);

        if (!issues.isEmpty()) throw new ValidationException(issues);
    }
}

