package com.eightfold.transformer.model;

import com.fasterxml.jackson.annotation.JsonInclude;

/** One education record. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class EducationEntry {
    public String institution;
    public String degree;
    public String field;
    public Integer endYear;

    public EducationEntry() {}
}

