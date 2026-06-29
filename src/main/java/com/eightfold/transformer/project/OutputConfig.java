package com.eightfold.transformer.project;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * Runtime, code-free output configuration. Reshapes the canonical record into a
 * requested schema: select a subset of fields, remap from a canonical path,
 * apply per-field normalization, toggle provenance/confidence, and choose the
 * missing-value policy.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class OutputConfig {

    /** Per-field projection spec. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class FieldSpec {
        /** Output key (may be dotted to nest, e.g. "contact.email"). */
        public String path;
        /** Canonical source path to read from. Defaults to {@link #path} when null. */
        public String from;
        /** Declared type: string | string[] | number | boolean | object. */
        public String type = "string";
        public boolean required = false;
        /** Optional per-field normalization: E164 | canonical | lower | upper. */
        public String normalize;

        public String source() { return from != null ? from : path; }
    }

    public List<FieldSpec> fields = new ArrayList<>();
    public boolean include_confidence = false;
    public boolean include_provenance = false;
    /** null | omit | error */
    public String on_missing = "null";
}

