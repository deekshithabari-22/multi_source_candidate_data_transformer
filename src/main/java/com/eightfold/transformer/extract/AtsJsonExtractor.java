package com.eightfold.transformer.extract;

import com.eightfold.transformer.model.EducationEntry;
import com.eightfold.transformer.model.ExperienceEntry;
import com.eightfold.transformer.model.ExtractedRecord;
import com.eightfold.transformer.model.SourceType;
import com.eightfold.transformer.normalize.TextNormalizer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;

/**
 * STRUCTURED source. An ATS JSON blob whose field names deliberately do NOT
 * match ours (e.g. {@code display_name}, {@code current_employer},
 * {@code work_history}). We map the foreign vocabulary onto the canonical model.
 *
 * <p>Accepts either a single object or an array / {@code {"candidates":[...]}}.
 */
public final class AtsJsonExtractor implements SourceExtractor {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Override public SourceType type() { return SourceType.ATS_JSON; }

    @Override
    public List<ExtractedRecord> extract(byte[] content) {
        List<ExtractedRecord> out = new ArrayList<>();
        if (content == null || content.length == 0) return out;
        try {
            JsonNode root = MAPPER.readTree(content);
            for (JsonNode node : candidates(root)) {
                ExtractedRecord rec = toRecord(node);
                if (rec != null) out.add(rec);
            }
        } catch (Exception ignore) {
            // Malformed JSON => no records, no crash.
        }
        return out;
    }

    private Iterable<JsonNode> candidates(JsonNode root) {
        if (root == null || root.isNull()) return List.of();
        if (root.isArray()) return root;
        JsonNode list = firstNode(root, "candidates", "applicants", "records", "data");
        if (list != null && list.isArray()) return list;
        return List.of(root); // single object
    }

    private ExtractedRecord toRecord(JsonNode n) {
        ExtractedRecord rec = new ExtractedRecord(SourceType.ATS_JSON);
        rec.fullName = TextNormalizer.normalizeName(
                text(n, "display_name", "full_name", "candidate_name", "name"));

        JsonNode contact = firstNode(n, "contact", "contact_info");
        String email = text(n, "email", "email_address");
        if (email == null && contact != null) email = text(contact, "email_address", "email");
        if (email != null) rec.emails.add(email.trim());

        String phone = text(n, "phone", "mobile", "phone_number");
        if (phone == null && contact != null) phone = text(contact, "mobile", "phone", "phone_number");
        if (phone != null) rec.phones.add(phone.trim());

        // Links.
        JsonNode links = firstNode(n, "links", "social", "profiles");
        rec.linkedin = pick(text(n, "linkedin_url", "linkedin"), links, "linkedin_url", "linkedin");
        rec.github   = pick(text(n, "github_url", "github"), links, "github_url", "github");
        rec.portfolio = pick(text(n, "portfolio_url", "website"), links, "portfolio_url", "website", "blog");

        // Location.
        JsonNode loc = firstNode(n, "location", "address");
        if (loc != null && loc.isObject()) {
            rec.city = TextNormalizer.blankToNull(text(loc, "city", "town"));
            rec.region = TextNormalizer.blankToNull(text(loc, "state", "region", "province"));
            rec.country = TextNormalizer.blankToNull(text(loc, "country", "country_code"));
        } else {
            String locStr = text(n, "location", "address");
            applyLocationString(rec, locStr);
        }

        rec.headline = TextNormalizer.blankToNull(text(n, "headline", "summary", "objective"));

        // Current role -> headline fallback + an experience entry.
        String curEmployer = text(n, "current_employer", "employer", "company");
        String curTitle = text(n, "job_title", "title", "role");
        if (curEmployer != null || curTitle != null) {
            ExperienceEntry e = new ExperienceEntry();
            e.company = TextNormalizer.blankToNull(curEmployer);
            e.title = TextNormalizer.blankToNull(curTitle);
            rec.experience.add(e);
            if (rec.headline == null && e.title != null) {
                rec.headline = e.company != null ? e.title + " at " + e.company : e.title;
            }
        }

        // Skills / competencies.
        JsonNode skills = firstNode(n, "competencies", "skills", "tags", "skill_set");
        if (skills != null && skills.isArray()) {
            for (JsonNode s : skills) {
                String v = s.isObject() ? text(s, "name", "skill", "label") : s.asText(null);
                if (v != null && !v.isBlank()) rec.skills.add(v.trim());
            }
        }

        // Work history.
        JsonNode work = firstNode(n, "work_history", "experience", "employment");
        if (work != null && work.isArray()) {
            for (JsonNode w : work) {
                ExperienceEntry e = new ExperienceEntry();
                e.company = TextNormalizer.blankToNull(text(w, "org", "company", "employer"));
                e.title = TextNormalizer.blankToNull(text(w, "role", "title", "position"));
                e.start = TextNormalizer.blankToNull(text(w, "from", "start", "start_date"));
                e.end = TextNormalizer.blankToNull(text(w, "to", "end", "end_date"));
                e.summary = TextNormalizer.blankToNull(text(w, "notes", "summary", "description"));
                if (e.company != null || e.title != null) rec.experience.add(e);
            }
        }

        // Schooling.
        JsonNode school = firstNode(n, "schooling", "education", "academics");
        if (school != null && school.isArray()) {
            for (JsonNode s : school) {
                EducationEntry ed = new EducationEntry();
                ed.institution = TextNormalizer.blankToNull(text(s, "school", "institution", "university"));
                ed.degree = TextNormalizer.blankToNull(text(s, "qualification", "degree"));
                ed.field = TextNormalizer.blankToNull(text(s, "major", "field", "specialization"));
                String yr = text(s, "year", "end_year", "graduation_year", "grad_year");
                if (yr != null) try { ed.endYear = Integer.parseInt(yr.trim().replaceAll("[^0-9]", "")); }
                                catch (NumberFormatException ignore) {}
                if (ed.institution != null) rec.education.add(ed);
            }
        }

        JsonNode yrs = firstNode(n, "years_experience", "total_experience", "yoe");
        if (yrs != null && yrs.isNumber()) rec.yearsExperience = yrs.asDouble();

        if (rec.fullName == null && rec.emails.isEmpty() && rec.phones.isEmpty()) return null;
        return rec;
    }

    private void applyLocationString(ExtractedRecord rec, String locStr) {
        String s = TextNormalizer.blankToNull(locStr);
        if (s == null) return;
        String[] parts = s.split(",");
        if (parts.length >= 1) rec.city = TextNormalizer.blankToNull(parts[0]);
        if (parts.length >= 2) rec.region = TextNormalizer.blankToNull(parts[1]);
        if (parts.length >= 3) rec.country = TextNormalizer.blankToNull(parts[parts.length - 1]);
    }

    // ---- JsonNode helpers ----

    private static String pick(String direct, JsonNode obj, String... keys) {
        if (direct != null) return direct;
        if (obj != null) return text(obj, keys);
        return null;
    }

    private static JsonNode firstNode(JsonNode n, String... keys) {
        if (n == null) return null;
        for (String k : keys) {
            JsonNode v = n.get(k);
            if (v != null && !v.isNull()) return v;
        }
        return null;
    }

    private static String text(JsonNode n, String... keys) {
        if (n == null) return null;
        for (String k : keys) {
            JsonNode v = n.get(k);
            if (v != null && !v.isNull() && v.isValueNode()) {
                String s = v.asText();
                if (s != null && !s.isBlank()) return s;
            }
        }
        return null;
    }
}

