package com.eightfold.transformer.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import java.util.ArrayList;
import java.util.List;

/**
 * The internal canonical record: one trustworthy profile per candidate.
 *
 * <p>This is the single source of truth produced by the merge stage. The
 * projection layer reads from this (never the other way around) so the engine
 * stays decoupled from any requested output shape.
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
@JsonPropertyOrder({
        "candidate_id", "full_name", "emails", "phones", "location", "links",
        "headline", "years_experience", "skills", "experience", "education",
        "provenance", "overall_confidence"
})
public class CanonicalProfile {
    public String candidate_id;
    public String full_name;
    public List<String> emails = new ArrayList<>();
    public List<String> phones = new ArrayList<>();
    public Location location = new Location();
    public Links links = new Links();
    public String headline;            // nullable
    public Double years_experience;    // nullable
    public List<Skill> skills = new ArrayList<>();
    public List<ExperienceEntry> experience = new ArrayList<>();
    public List<EducationEntry> education = new ArrayList<>();
    public List<Provenance> provenance = new ArrayList<>();
    public double overall_confidence;

    public CanonicalProfile() {}
}

