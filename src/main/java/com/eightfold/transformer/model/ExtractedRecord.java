package com.eightfold.transformer.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Per-source extracted + normalized view of a candidate, produced by an
 * extractor and refined by the normalize stage. Many of these (across sources)
 * are merged into a single {@link CanonicalProfile}.
 *
 * <p>Every field is optional: a garbage/empty source simply leaves fields null.
 */
public class ExtractedRecord {
    public SourceType source;

    public String fullName;
    public List<String> emails = new ArrayList<>();
    public List<String> phones = new ArrayList<>();
    public String city;
    public String region;
    public String country;
    public String linkedin;
    public String github;
    public String portfolio;
    public String other;
    public String headline;
    public Double yearsExperience;
    public List<String> skills = new ArrayList<>();
    public List<ExperienceEntry> experience = new ArrayList<>();
    public List<EducationEntry> education = new ArrayList<>();

    public ExtractedRecord() {}
    public ExtractedRecord(SourceType source) { this.source = source; }

    /** True if this record carries any usable signal after normalization. */
    public boolean hasSignal() {
        return fullName != null || !emails.isEmpty() || !phones.isEmpty()
                || !skills.isEmpty() || !experience.isEmpty() || !education.isEmpty()
                || headline != null || yearsExperience != null
                || github != null || linkedin != null || portfolio != null;
    }
}

