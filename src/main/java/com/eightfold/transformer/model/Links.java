package com.eightfold.transformer.model;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Canonical external links for a candidate. */
@JsonInclude(JsonInclude.Include.ALWAYS)
public class Links {
    public String linkedin;
    public String github;
    public String portfolio;
    public String other;

    public Links() {}
}

