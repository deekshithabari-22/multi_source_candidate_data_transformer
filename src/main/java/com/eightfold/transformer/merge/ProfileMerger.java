package com.eightfold.transformer.merge;

import com.eightfold.transformer.model.*;
import com.eightfold.transformer.normalize.SkillCanonicalizer;
import com.eightfold.transformer.normalize.TextNormalizer;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/**
 * Step "merge + confidence": folds a cluster of per-source records into ONE
 * canonical profile, recording provenance and confidence for every value.
 *
 * <h3>Conflict-resolution policy</h3>
 * For a single-valued field we group the candidate values, score each group with
 * a noisy-OR over its sources' reliabilities, and pick the highest-scoring group.
 * Ties break deterministically by (max single-source reliability, source order,
 * value). List fields (emails, phones, skills) are unioned. Free-text/recruiter
 * notes have low reliability, so they fill gaps rather than overriding structured
 * data - honoring "wrong-but-confident is worse than honestly-empty".
 */
public final class ProfileMerger {

    private final SkillCanonicalizer skills = new SkillCanonicalizer();

    private record Candidate(SourceType source, String value) {}
    private record ScalarPick(String value, double confidence, SourceType winner, int distinct, int support) {}

    public CanonicalProfile merge(List<ExtractedRecord> cluster) {
        CanonicalProfile p = new CanonicalProfile();
        List<Double> fieldConfidences = new ArrayList<>();

        // ---- full_name ----
        ScalarPick name = resolveScalar(collect(cluster, r -> r.fullName));
        if (name != null) {
            p.full_name = name.value();
            prov(p, "full_name", name);
            fieldConfidences.add(name.confidence());
        }

        // ---- emails / phones (union) ----
        unionList(cluster, p, true);   // emails
        unionList(cluster, p, false);  // phones

        // ---- location (per sub-field) ----
        ScalarPick city = resolveScalar(collect(cluster, r -> r.city));
        ScalarPick region = resolveScalar(collect(cluster, r -> r.region));
        ScalarPick country = resolveScalar(collect(cluster, r -> r.country));
        if (city != null)    { p.location.city = city.value();      prov(p, "location.city", city); fieldConfidences.add(city.confidence()); }
        if (region != null)  { p.location.region = region.value();  prov(p, "location.region", region); }
        if (country != null) { p.location.country = country.value();prov(p, "location.country", country); fieldConfidences.add(country.confidence()); }

        // ---- links ----
        ScalarPick linkedin = resolveScalar(collect(cluster, r -> r.linkedin));
        ScalarPick github = resolveScalar(collect(cluster, r -> r.github));
        ScalarPick portfolio = resolveScalar(collect(cluster, r -> r.portfolio));
        ScalarPick other = resolveScalar(collect(cluster, r -> r.other));
        if (linkedin != null)  { p.links.linkedin = linkedin.value();   prov(p, "links.linkedin", linkedin); }
        if (github != null)    { p.links.github = github.value();       prov(p, "links.github", github); }
        if (portfolio != null) { p.links.portfolio = portfolio.value(); prov(p, "links.portfolio", portfolio); }
        if (other != null)     { p.links.other = other.value();         prov(p, "links.other", other); }

        // ---- headline ----
        ScalarPick headline = resolveScalar(collect(cluster, r -> r.headline));
        if (headline != null) { p.headline = headline.value(); prov(p, "headline", headline); fieldConfidences.add(headline.confidence()); }

        // ---- experience / education ----
        p.experience = mergeExperience(cluster);
        p.education = mergeEducation(cluster);

        // ---- years_experience (explicit, else derived from experience span) ----
        resolveYears(cluster, p, fieldConfidences);

        // ---- skills ----
        mergeSkills(cluster, p, fieldConfidences);

        // ---- identity + overall confidence ----
        p.candidate_id = candidateId(p);
        p.overall_confidence = fieldConfidences.isEmpty() ? 0.0
                : Confidence.round(fieldConfidences.stream().mapToDouble(d -> d).average().orElse(0.0));

        // Stable provenance ordering.
        p.provenance.sort(Comparator.comparing(pr -> pr.field));
        return p;
    }

    // ---------------- scalar resolution ----------------

    private interface Getter { String get(ExtractedRecord r); }

    private List<Candidate> collect(List<ExtractedRecord> cluster, Getter g) {
        List<Candidate> out = new ArrayList<>();
        for (ExtractedRecord r : cluster) {
            String v = g.get(r);
            if (v != null && !v.isBlank()) out.add(new Candidate(r.source, v));
        }
        return out;
    }

    /** Pick the winning value for a single-valued field. */
    private ScalarPick resolveScalar(List<Candidate> candidates) {
        if (candidates.isEmpty()) return null;

        // Group identical values; track supporting sources.
        Map<String, List<SourceType>> byValue = new LinkedHashMap<>();
        for (Candidate c : candidates) {
            byValue.computeIfAbsent(c.value(), k -> new ArrayList<>()).add(c.source());
        }

        String bestValue = null;
        double bestScore = -1;
        SourceType bestWinner = null;
        for (Map.Entry<String, List<SourceType>> e : byValue.entrySet()) {
            List<Double> weights = e.getValue().stream().map(SourceType::reliability).toList();
            double score = Confidence.noisyOr(weights);
            SourceType topSource = e.getValue().stream()
                    .max(Comparator.comparingDouble(SourceType::reliability)).orElse(null);
            // Deterministic tie-break: score, then best single source reliability,
            // then source ordinal, then value.
            if (better(score, topSource, e.getKey(), bestScore, bestWinner, bestValue)) {
                bestScore = score; bestValue = e.getKey(); bestWinner = topSource;
            }
        }
        double conf = Confidence.penalizeForConflict(bestScore, byValue.size());
        return new ScalarPick(bestValue, conf, bestWinner, byValue.size(), candidates.size());
    }

    private boolean better(double score, SourceType src, String val,
                           double bestScore, SourceType bestSrc, String bestVal) {
        if (bestVal == null) return true;
        if (score != bestScore) return score > bestScore;
        double r1 = src.reliability(), r2 = bestSrc.reliability();
        if (r1 != r2) return r1 > r2;
        if (src != bestSrc) return src.ordinal() < bestSrc.ordinal();
        return val.compareTo(bestVal) < 0;
    }

    private void prov(CanonicalProfile p, String field, ScalarPick pick) {
        String method;
        if (pick.distinct() > 1) method = "highest_reliability"; // conflict resolved
        else if (pick.support() > 1) method = "agreement";        // multiple sources, one value
        else method = "single_source";
        p.provenance.add(new Provenance(field, pick.winner().id(), method));
    }

    // ---------------- list fields ----------------

    private void unionList(List<ExtractedRecord> cluster, CanonicalProfile p, boolean emails) {
        // Preserve first-seen order across sources by reliability (high first) for stability.
        List<ExtractedRecord> ordered = new ArrayList<>(cluster);
        ordered.sort(Comparator.comparingDouble((ExtractedRecord r) -> -r.source.reliability())
                .thenComparing(r -> r.source.ordinal()));
        LinkedHashMap<String, SourceType> seen = new LinkedHashMap<>();
        for (ExtractedRecord r : ordered) {
            for (String v : (emails ? r.emails : r.phones)) {
                if (v != null && !seen.containsKey(v)) seen.put(v, r.source);
            }
        }
        int i = 0;
        for (Map.Entry<String, SourceType> e : seen.entrySet()) {
            if (emails) p.emails.add(e.getKey()); else p.phones.add(e.getKey());
            p.provenance.add(new Provenance((emails ? "emails[" : "phones[") + i + "]",
                    e.getValue().id(), "union"));
            i++;
        }
    }

    // ---------------- skills ----------------

    private void mergeSkills(List<ExtractedRecord> cluster, CanonicalProfile p, List<Double> fieldConfidences) {
        // canonical name -> (sources, known)
        Map<String, LinkedHashSet<SourceType>> sources = new LinkedHashMap<>();
        Map<String, Boolean> known = new HashMap<>();
        for (ExtractedRecord r : cluster) {
            for (String raw : r.skills) {
                SkillCanonicalizer.Result res = skills.canonicalize(raw);
                if (res == null) continue;
                sources.computeIfAbsent(res.canonical(), k -> new LinkedHashSet<>()).add(r.source);
                known.merge(res.canonical(), res.known(), (a, b) -> a || b);
            }
        }
        List<Skill> result = new ArrayList<>();
        for (Map.Entry<String, LinkedHashSet<SourceType>> e : sources.entrySet()) {
            List<Double> weights = e.getValue().stream().map(SourceType::reliability).toList();
            double conf = Confidence.noisyOr(weights);
            if (!known.getOrDefault(e.getKey(), false)) conf = Confidence.round(conf * 0.85);
            List<String> srcIds = e.getValue().stream().map(SourceType::id).sorted().toList();
            result.add(new Skill(e.getKey(), conf, new ArrayList<>(srcIds)));
        }
        // Deterministic: confidence desc, then name asc.
        result.sort(Comparator.comparingDouble((Skill s) -> -s.confidence).thenComparing(s -> s.name));
        p.skills = result;
        int i = 0;
        for (Skill s : result) {
            p.provenance.add(new Provenance("skills[" + i + "].name",
                    String.join("+", s.sources), "canonicalized_union"));
            fieldConfidences.add(s.confidence);
            i++;
        }
    }

    // ---------------- experience / education ----------------

    private List<ExperienceEntry> mergeExperience(List<ExtractedRecord> cluster) {
        Map<String, ExperienceEntry> byKey = new LinkedHashMap<>();
        // Higher reliability sources first so their fields win on merge.
        List<ExtractedRecord> ordered = new ArrayList<>(cluster);
        ordered.sort(Comparator.comparingDouble((ExtractedRecord r) -> -r.source.reliability()));
        for (ExtractedRecord r : ordered) {
            for (ExperienceEntry e : r.experience) {
                String key = key(e.company) + "|" + key(e.title);
                ExperienceEntry t = byKey.computeIfAbsent(key, k -> new ExperienceEntry());
                t.company = coalesce(t.company, e.company);
                t.title = coalesce(t.title, e.title);
                t.start = coalesce(t.start, e.start);
                t.end = coalesce(t.end, e.end);
                t.summary = coalesce(t.summary, e.summary);
            }
        }
        List<ExperienceEntry> list = new ArrayList<>(byKey.values());
        list.sort(Comparator.comparing((ExperienceEntry e) -> e.start == null ? "" : e.start).reversed()
                .thenComparing(e -> e.company == null ? "" : e.company));
        return list;
    }

    private List<EducationEntry> mergeEducation(List<ExtractedRecord> cluster) {
        Map<String, EducationEntry> byKey = new LinkedHashMap<>();
        List<ExtractedRecord> ordered = new ArrayList<>(cluster);
        ordered.sort(Comparator.comparingDouble((ExtractedRecord r) -> -r.source.reliability()));
        for (ExtractedRecord r : ordered) {
            for (EducationEntry e : r.education) {
                String key = key(e.institution) + "|" + key(e.degree);
                EducationEntry t = byKey.computeIfAbsent(key, k -> new EducationEntry());
                t.institution = coalesce(t.institution, e.institution);
                t.degree = coalesce(t.degree, e.degree);
                t.field = coalesce(t.field, e.field);
                if (t.endYear == null) t.endYear = e.endYear;
            }
        }
        List<EducationEntry> list = new ArrayList<>(byKey.values());
        list.sort(Comparator.comparing((EducationEntry e) -> e.endYear == null ? 0 : e.endYear).reversed()
                .thenComparing(e -> e.institution == null ? "" : e.institution));
        return list;
    }

    private void resolveYears(List<ExtractedRecord> cluster, CanonicalProfile p, List<Double> fieldConfidences) {
        // Explicit value from the most reliable source wins.
        ExtractedRecord best = null;
        for (ExtractedRecord r : cluster) {
            if (r.yearsExperience != null) {
                if (best == null || r.source.reliability() > best.source.reliability()) best = r;
            }
        }
        if (best != null) {
            p.years_experience = best.yearsExperience;
            p.provenance.add(new Provenance("years_experience", best.source.id(), "explicit"));
            fieldConfidences.add(best.source.reliability());
            return;
        }
        // Derive from experience span if dated entries exist.
        String min = null, max = null;
        for (ExperienceEntry e : p.experience) {
            if (e.start != null && (min == null || e.start.compareTo(min) < 0)) min = e.start;
            if (e.end != null && (max == null || e.end.compareTo(max) > 0)) max = e.end;
        }
        if (min != null && max != null && max.compareTo(min) >= 0) {
            double years = monthsBetween(min, max) / 12.0;
            p.years_experience = Math.round(years * 10.0) / 10.0;
            p.provenance.add(new Provenance("years_experience", "derived", "experience_span"));
            fieldConfidences.add(0.6);
        }
    }

    private static int monthsBetween(String a, String b) {
        int ya = Integer.parseInt(a.substring(0, 4)), ma = Integer.parseInt(a.substring(5));
        int yb = Integer.parseInt(b.substring(0, 4)), mb = Integer.parseInt(b.substring(5));
        return (yb - ya) * 12 + (mb - ma);
    }

    // ---------------- identity ----------------

    private String candidateId(CanonicalProfile p) {
        String basis;
        if (!p.emails.isEmpty()) basis = "email:" + p.emails.get(0);
        else if (p.full_name != null) basis = "name:" + TextNormalizer.nameKey(p.full_name);
        else if (!p.phones.isEmpty()) basis = "phone:" + p.phones.get(0);
        else basis = "anon:" + p.hashCode();
        return "cand_" + sha1Hex(basis).substring(0, 12);
    }

    private static String sha1Hex(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-1").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(s.hashCode());
        }
    }

    private static String coalesce(String a, String b) { return a != null ? a : b; }
    private static String key(String s) { return s == null ? "" : s.trim().toLowerCase(Locale.ENGLISH); }
}




