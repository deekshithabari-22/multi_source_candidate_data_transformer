package com.eightfold.transformer.model;

import com.fasterxml.jackson.annotation.JsonInclude;

/** One employment record. Dates are normalized to YYYY-MM (or null). */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ExperienceEntry {
    public String company;
    public String title;
    public String start; // YYYY-MM
    public String end;    // YYYY-MM or null (present)
    public String summary;

    public ExperienceEntry() {}
}

