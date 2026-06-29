package com.eightfold.transformer.model;

import com.fasterxml.jackson.annotation.JsonInclude;

/** A canonicalized skill with an aggregated confidence and contributing sources. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class Skill {
    public String name;
    public double confidence;
    public java.util.List<String> sources = new java.util.ArrayList<>();

    public Skill() {}
    public Skill(String name, double confidence, java.util.List<String> sources) {
        this.name = name; this.confidence = confidence; this.sources = sources;
    }
}

